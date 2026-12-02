# Integração acadêmica com Apache Camel e Redis

O Sistema de Gestão Acadêmica (SGA) cadastra um estudante e informa se seu
vínculo permite empréstimos. O Sistema de Biblioteca (SB) recebe esse cadastro
e informa ao SGA quando o estudante tem uma pendência de empréstimo. O exemplo
implementa os dois sentidos de integração usando bancos e modelos locais
distintos. O recorte cobre o cadastro do estudante e as atualizações de vínculo
e de pendência de biblioteca.

A implementação segue o estudo de caso do [tutorial Integrador Redis II](https://github.com/marceloakira/tutorials/tree/main/integrador-redis2)
e reúne os componentes em três módulos Maven executáveis independentes.

## Módulos

| Módulo | Responsabilidade | Tecnologias |
| --- | --- | --- |
| [persistencia-orm](persistencia-orm) | Mantém o cadastro e o vínculo acadêmico. Guarda uma projeção da pendência de biblioteca. | Spring Boot, ORMLite, SQLite |
| [persistencia-odm](persistencia-odm) | Mantém a pendência de biblioteca. Guarda uma projeção do cadastro acadêmico. | Spring Boot, Spring Data MongoDB, MongoDB |
| [integrador](integrador) | Assina o Redis, normaliza os eventos e roteia cada projeção à API de destino. | Apache Camel, Spring Boot, Spring Data Redis com Lettuce |

## Conceitos e rotas

| Padrão | Aplicação no exemplo |
| --- | --- |
| **Event Message** | Um evento JSON informa a origem, o tipo, o UUID do estudante, a versão da alteração e os dados locais. |
| **Publish-Subscribe Channel** | Os sistemas publicam em `academico.estudantes.v1`. O Redis entrega a mensagem aos assinantes ativos. |
| **Event-Driven Consumer** | O listener Redis recebe a mensagem e aciona `direct:crud` usando um `ProducerTemplate` Camel. |
| **Message Translator** | `NormalizarEvento` implementa `Processor` para validar os dados e traduzi-los para `EventoCanonico`. O processador de projeção converte o evento canônico no corpo da chamada HTTP de destino. |
| **Content-Based Router** | A rota `receber-evento-redis` escolhe a rota `sga-para-biblioteca` ou `biblioteca-para-sga`, de acordo com a combinação de origem e tipo, validada pelo processador. |
| **Canonical Data Model** | Os tipos `Academico` e `Biblioteca` compartilham o UUID e a versão da alteração. Cada tipo carrega os campos do domínio que lhe compete. |
| **Idempotent Receiver** | Cada destino registra a maior versão aplicada do outro domínio. Versões iguais ou anteriores mantêm a projeção existente. |

```mermaid
flowchart LR
    SGA["SGA · SQLite"]
    REDIS["Redis Pub/Sub"]
    CAMEL["Camel · validação e roteamento"]
    SB["Biblioteca · MongoDB"]
    SGA -->|"Evento acadêmico"| REDIS
    SB -->|"Evento de biblioteca"| REDIS
    REDIS -->|"Assinatura"| CAMEL
    CAMEL -->|"PUT da projeção acadêmica"| SB
    CAMEL -->|"PUT da projeção de biblioteca"| SGA
```

As APIs públicas gravam no banco local antes de publicar. As APIs internas
aplicam projeções sem gerar um novo evento, encerrando o fluxo e evitando ciclos.

## Modelagem

| Conceito | SQLite / ORM | Canônico | MongoDB / ODM |
| --- | --- | --- | --- |
| Identidade | `id` inteiro e `id_canonico` único | `idCanonico` (UUID) | `_id` (ObjectId) e `idCanonico` único |
| Nome | `nome_completo` | `prenome` e `sobrenome` no evento acadêmico | Subdocumento `nome` com `prenome` e `sobrenome` |
| Vínculo acadêmico | `ATIVA`, `TRANCADA` ou `CANCELADA` | `ATIVO` ou `INATIVO` no evento acadêmico | `situacaoMatricula` |
| Pendência da biblioteca | `status_biblioteca` projetado | `QUITADO` ou `EM_ABERTO` no evento de biblioteca | `statusBiblioteca` administrado localmente |
| Controle de ordem | `versao_academica` e `versao_biblioteca` | `versao` do domínio de origem | `versaoAcademica` e `versaoBiblioteca` |

O mesmo UUID acompanha o estudante nos dois bancos. Cada banco mantém o próprio
identificador local e o vínculo com o UUID. Assim, o mapeamento de IDs fica nas
duas persistências, com unicidade garantida em cada uma. O cliente fornece o UUID
no primeiro cadastro e o reutiliza nas consultas e alterações.

O normalizador separa o nome no primeiro espaço após compactar os espaços
em branco. Por exemplo, `Ana Clara de Souza` resulta em `Ana` e
`Clara de Souza`. Um nome único é mantido no prenome, com sobrenome vazio.
A matrícula `ATIVA` torna-se `ATIVO`. `TRANCADA` e `CANCELADA` tornam-se
`INATIVO`. O valor inicial da pendência é `QUITADO`.

O canal transporta eventos com dados da origem. Este é um exemplo de mensagem
emitida pelo SGA, antes da tradução canônica:

```json
{
  "schemaVersion": 1,
  "origem": "SGA",
  "tipo": "VINCULO_ATUALIZADO",
  "idCanonico": "3ca780a5-de94-4e04-ade8-0960be220150",
  "versao": 1,
  "dados": {"nomeCompleto": "Ana Clara de Souza", "vinculo": "ATIVA"}
}
```

O evento do SB usa `origem: "SB"`, `tipo: "BIBLIOTECA_ATUALIZADA"` e
`dados: {"statusBiblioteca": "EM_ABERTO"}`. Cada origem incrementa a versão dos
seus dados para aquele UUID. O processador valida o esquema, o tipo, o UUID e
a versão antes de encaminhar o conteúdo.

## Compilação e execução

Pré-requisitos: JDK 21, Maven 3.9+, Docker com Compose v2, `curl` para os
exemplos e Python 3 para o teste de ponta a ponta. Os comandos de exemplo
usam Bash (Linux, macOS, WSL ou Git Bash).

Na raiz do repositório:

```bash
mvn clean verify
docker compose up -d --wait
```

Execute os comandos abaixo a partir da raiz, usando um terminal por processo.
Aguarde o log de inicialização das duas APIs e do integrador antes de gravar
o primeiro estudante.

```bash
# Terminal 1 — SGA, na porta 8081
java -jar persistencia-orm/target/persistencia-orm-1.0.0.jar

# Terminal 2 — biblioteca, na porta 8082
java -jar persistencia-odm/target/persistencia-odm-1.0.0.jar

# Terminal 3 — integrador, sem porta HTTP
java -jar integrador/target/integrador-1.0.0.jar
```

| Variável | Padrão | Onde se aplica |
| --- | --- | --- |
| `REDIS_URL` | `redis://127.0.0.1:6379` | Três módulos |
| `INTEGRACAO_CANAL` | `academico.estudantes.v1` | Três módulos |
| `SQLITE_PATH` | `dados/sga.sqlite` | SGA |
| `MONGO_URI` | `mongodb://127.0.0.1:27017/biblioteca` | Biblioteca |
| `SGA_URL` | `http://127.0.0.1:8081` | Integrador e teste de ponta a ponta |
| `SB_URL` | `http://127.0.0.1:8082` | Integrador e teste de ponta a ponta |

As duas APIs escutam em loopback para o laboratório. O arquivo SQLite e o
volume do MongoDB preservam os dados entre execuções. Ao terminar, encerre
os processos Java com `Ctrl+C` e execute `docker compose down`.

## Exemplo de execução

| API | Método e caminho | Efeito |
| --- | --- | --- |
| SGA | `PUT /estudantes/{uuid}` | Cadastra ou atualiza o nome e o vínculo. Publica o evento acadêmico. |
| SGA | `GET /estudantes/{uuid}` | Consulta a linha local, incluindo a pendência projetada. |
| SB | `PUT /usuarios/{uuid}/biblioteca` | Atualiza a pendência e publica o evento. Exige o cadastro já sincronizado. |
| SB | `GET /usuarios/{uuid}` | Consulta o documento local, incluindo a matrícula projetada. |

Cadastre o estudante no SGA:

```bash
ID=3ca780a5-de94-4e04-ade8-0960be220150

curl -fsS -X PUT "http://127.0.0.1:8081/estudantes/$ID" \
  -H 'Content-Type: application/json' \
  --data '{"nomeCompleto":"Ana Clara de Souza","vinculo":"ATIVA"}'
```

Consulte o usuário no SB após a projeção. Em uma primeira execução, o
documento retorna `nome.prenome = Ana`, `nome.sobrenome = Clara de Souza`,
`situacaoMatricula = ATIVO` e `versaoAcademica = 1`. O UUID é o mesmo e
`idLocal` é o ObjectId do documento.

```bash
curl -fsS "http://127.0.0.1:8082/usuarios/$ID"
```

Registre uma pendência no SB. Após a projeção, o SGA retorna
`statusBiblioteca = EM_ABERTO` e, na primeira atualização, `versaoBiblioteca = 1`.

```bash
curl -fsS -X PUT "http://127.0.0.1:8082/usuarios/$ID/biblioteca" \
  -H 'Content-Type: application/json' \
  --data '{"statusBiblioteca":"EM_ABERTO"}'

curl -fsS "http://127.0.0.1:8081/estudantes/$ID"
```

Como o processamento é assíncrono, aguarde o log de projeção no integrador
ou repita o `GET` se a alteração ainda não aparecer. Se quiser observar os
eventos antes da tradução, abra um terminal e inicie a assinatura antes
de enviar os comandos PUT:

```bash
docker compose exec redis redis-cli SUBSCRIBE academico.estudantes.v1
```

## Testes

`mvn clean verify` compila e empacota os três módulos e executa testes
automatizados do normalizador. Eles cobrem o nome composto e o nome único,
os três estados acadêmicos, o evento de biblioteca e a rejeição de combinações
origem/tipo e versões inválidas. Esta etapa dispensa serviços externos em execução.

Com os serviços e módulos ativos, execute:

```bash
python3 testes/e2e.py
```

O teste cria um UUID a cada execução. Ele publica pelos endpoints reais,
aguarda as projeções nos dois bancos e verifica o cadastro, a abertura e
quitação da pendência, o trancamento e a preservação dos IDs locais. Ele
também reenvia projeções de versão igual e anterior aos endpoints internos
para verificar a idempotência dos dois destinos. Saída observada com Redis 8.0.2 e MongoDB 7.0.48 executados localmente:

```text
OK — cadastro SGA → Redis → Camel → MongoDB com nome traduzido
OK — abertura e quitação da pendência MongoDB → Redis → Camel → SQLite
OK — trancamento atualizado no mesmo documento MongoDB e sem republicação
OK — projeções duplicadas e atrasadas ignoradas nas duas bases
UUID do teste: 25f3a223-8881-4614-bcdc-4ba8e5d4d9fe
```

## Comportamento em falhas

O Redis Pub/Sub usa entrega *at-most-once*. Uma publicação pode se perder se
o assinante estiver desconectado. O número devolvido pelo Redis conta assinantes
e a resposta HTTP da origem confirma a gravação local e a publicação, sem
confirmar a gravação no destino. O cenário de laboratório usa uma instância
de cada aplicação. Execute o integrador antes das gravações e use o teste
de ponta a ponta para confirmar as projeções.

Se o Redis estiver inacessível ou reportar zero assinantes, a API responde
`503` e preserva a alteração local. Depois de recuperar a infraestrutura,
repita o PUT com o **estado local atual** para publicar novamente. A rota
tenta novamente até duas vezes em caso de erro de conexão ou HTTP 5xx do
destino. Eventos inválidos e erros esgotados aparecem no log do integrador.
Edições feitas diretamente nos bancos ficam fora desse fluxo de publicação.

## Referências

- [Marcelo Akira — Integrador Redis II](https://github.com/marceloakira/tutorials/tree/main/integrador-redis2)
- [Apache Camel — ProducerTemplate](https://camel.apache.org/manual/producertemplate.html)
- [Redis — Pub/Sub e semântica de entrega](https://redis.io/docs/latest/develop/pubsub/)
- [Enterprise Integration Patterns — Canonical Data Model](https://www.enterpriseintegrationpatterns.com/patterns/messaging/CanonicalDataModel.html)
