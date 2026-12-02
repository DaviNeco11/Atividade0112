package br.edu.exemplo.integrador;

import java.util.UUID;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.springframework.stereotype.Component;

@Component
final class NormalizarEvento implements Processor {
    static final String DESTINO = "destino";
    private static final Pattern ESPACOS = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private final ObjectMapper json;

    NormalizarEvento(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public void process(Exchange exchange) throws Exception {
        JsonNode entrada = json.readTree(exchange.getMessage().getBody(String.class));
        if (entrada == null || !entrada.isObject()) {
            throw new IllegalArgumentException("O evento deve ser um objeto JSON");
        }
        JsonNode schema = entrada.path("schemaVersion");
        if (!schema.isIntegralNumber() || !schema.canConvertToInt() || schema.intValue() != 1) {
            throw new IllegalArgumentException("Versão de esquema desconhecida");
        }

        String uuidRecebido = texto(entrada, "idCanonico");
        UUID id = UUID.fromString(uuidRecebido);
        if (!id.toString().equalsIgnoreCase(uuidRecebido)) {
            throw new IllegalArgumentException("UUID inválido");
        }
        JsonNode versao = entrada.path("versao");
        if (!versao.isIntegralNumber() || !versao.canConvertToLong() || versao.longValue() <= 0) {
            throw new IllegalArgumentException("A versão do evento deve ser um inteiro positivo");
        }

        JsonNode dados = entrada.path("dados");
        String chave = texto(entrada, "origem") + "/" + texto(entrada, "tipo");
        switch (chave) {
            case "SGA/VINCULO_ATUALIZADO" -> {
                exchange.getMessage().setBody(deAcademico(id, versao.longValue(), dados));
                exchange.getMessage().setHeader(DESTINO, "SB");
            }
            case "SB/BIBLIOTECA_ATUALIZADA" -> {
                var status = EventoCanonico.StatusBiblioteca.valueOf(texto(dados, "statusBiblioteca"));
                exchange.getMessage().setBody(new EventoCanonico.Biblioteca(id, versao.longValue(), status));
                exchange.getMessage().setHeader(DESTINO, "SGA");
            }
            default -> throw new IllegalArgumentException("Combinação de origem e tipo não suportada");
        }
    }

    private static EventoCanonico.Academico deAcademico(UUID id, long versao, JsonNode dados) {
        String nome = texto(dados, "nomeCompleto");
        if (nome.length() > 160) {
            throw new IllegalArgumentException("Nome completo excede 160 caracteres");
        }
        String nomeNormalizado = ESPACOS.matcher(nome).replaceAll(" ").strip();
        if (nomeNormalizado.isEmpty()) {
            throw new IllegalArgumentException("Nome completo em branco");
        }
        String[] partes = ESPACOS.split(nomeNormalizado, 2);
        String sobrenome = partes.length == 2 ? partes[1] : "";
        var situacao = switch (texto(dados, "vinculo")) {
            case "ATIVA" -> EventoCanonico.SituacaoAcademica.ATIVO;
            case "TRANCADA", "CANCELADA" -> EventoCanonico.SituacaoAcademica.INATIVO;
            default -> throw new IllegalArgumentException("Vínculo acadêmico não reconhecido");
        };
        return new EventoCanonico.Academico(id, versao, partes[0], sobrenome, situacao);
    }

    private static String texto(JsonNode objeto, String campo) {
        JsonNode valor = objeto.path(campo);
        if (!valor.isTextual() || valor.textValue().isBlank()) {
            throw new IllegalArgumentException("Campo ausente ou inválido: " + campo);
        }
        return valor.textValue();
    }
}
