#!/usr/bin/env python3
"""Exercita as APIs dos três módulos e consulta os dados gravados nos dois bancos."""
import json
import os
import time
import uuid
from urllib.error import HTTPError
from urllib.request import Request, urlopen

SGA = os.environ.get("SGA_URL", "http://127.0.0.1:8081").rstrip("/")
SB = os.environ.get("SB_URL", "http://127.0.0.1:8082").rstrip("/")


def requisicao(url, dados=None, esperados=(200,)):
    if dados is None:
        request = Request(url)
    else:
        request = Request(url, method="PUT", data=json.dumps(dados).encode(),
                          headers={"Content-Type": "application/json"})
    try:
        with urlopen(request, timeout=4) as response:
            codigo, corpo = response.status, response.read()
    except HTTPError as exc:
        codigo, corpo = exc.code, exc.read()
    if codigo not in esperados:
        raise AssertionError(f"{request.get_method()} {url}: HTTP {codigo}, esperado {esperados}. {corpo!r}")
    return json.loads(corpo) if codigo == 200 and corpo else None


def aguardar(url, campos):
    limite = time.monotonic() + 12
    recebido = None
    while time.monotonic() < limite:
        recebido = requisicao(url, esperados=(200, 404))
        if recebido is not None and all(recebido.get(chave) == valor for chave, valor in campos.items()):
            return recebido
        time.sleep(0.2)
    raise AssertionError(f"{url}: esperado {campos!r}, recebido {recebido!r}")


def verificar(condicao, mensagem):
    if not condicao:
        raise AssertionError(mensagem)


def main():
    id_canonico = str(uuid.uuid4())
    estudante = f"{SGA}/estudantes/{id_canonico}"
    usuario = f"{SB}/usuarios/{id_canonico}"
    biblioteca = f"{usuario}/biblioteca"

    requisicao(biblioteca, {"statusBiblioteca": "EM_ABERTO"}, esperados=(404,))
    requisicao(estudante, {"nomeCompleto": "", "vinculo": "ATIVA"}, esperados=(400,))

    criado = requisicao(estudante, {"nomeCompleto": "Ana Clara de Souza", "vinculo": "ATIVA"})
    replicado = aguardar(usuario, {
        "idCanonico": id_canonico, "nome": {"prenome": "Ana", "sobrenome": "Clara de Souza"},
        "situacaoMatricula": "ATIVO", "versaoAcademica": 1, "versaoBiblioteca": 0,
    })
    verificar(isinstance(criado["idLocal"], int), "SQLite deve ter um ID local inteiro")
    verificar(len(replicado["idLocal"]) == 24, "MongoDB deve ter um ObjectId")
    print("OK — cadastro SGA → Redis → Camel → MongoDB com nome traduzido")

    requisicao(biblioteca, {"statusBiblioteca": "EM_ABERTO"})
    aguardar(estudante, {"statusBiblioteca": "EM_ABERTO", "versaoBiblioteca": 1})
    requisicao(biblioteca, {"statusBiblioteca": "QUITADO"})
    aguardar(estudante, {"statusBiblioteca": "QUITADO", "versaoBiblioteca": 2})
    print("OK — abertura e quitação da pendência MongoDB → Redis → Camel → SQLite")

    requisicao(estudante, {"nomeCompleto": "Ana Clara de Souza", "vinculo": "TRANCADA"})
    aguardar(usuario, {"idLocal": replicado["idLocal"], "situacaoMatricula": "INATIVO",
                       "versaoAcademica": 2, "statusBiblioteca": "QUITADO", "versaoBiblioteca": 2})
    print("OK — trancamento atualizado no mesmo documento MongoDB e sem republicação")

    for versao in (2, 1):
        requisicao(f"{SB}/interno/usuarios/{id_canonico}/academico",
                   {"prenome": "Dados", "sobrenome": "Antigos", "situacaoMatricula": "ATIVO",
                    "versao": versao}, esperados=(204,))
        requisicao(f"{SGA}/interno/estudantes/{id_canonico}/biblioteca",
                   {"statusBiblioteca": "EM_ABERTO", "versao": versao}, esperados=(204,))
    aguardar(usuario, {"idLocal": replicado["idLocal"], "situacaoMatricula": "INATIVO",
                       "versaoAcademica": 2})
    aguardar(estudante, {"idLocal": criado["idLocal"], "statusBiblioteca": "QUITADO",
                         "versaoAcademica": 2, "versaoBiblioteca": 2})
    print("OK — projeções duplicadas e atrasadas ignoradas nas duas bases")
    print(f"UUID do teste: {id_canonico}")


if __name__ == "__main__":
    main()
