package br.edu.exemplo.integrador;

import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NormalizarEventoTest {
    private static final UUID ID = UUID.fromString("3ca780a5-de94-4e04-ade8-0960be220150");
    private final DefaultCamelContext camel = new DefaultCamelContext();
    private final DefaultExchange exchange = new DefaultExchange(camel);
    private final NormalizarEvento normalizador = new NormalizarEvento(new ObjectMapper());

    @AfterEach
    void fecharCamel() throws Exception {
        camel.close();
    }

    @Test
    void separaNomeCompostoEPreservaOMesmoUuid() throws Exception {
        processar("SGA", "VINCULO_ATUALIZADO", "3",
                """
                {"nomeCompleto":"  Ana   Clara de Souza  ","vinculo":"ATIVA"}
                """);
        assertEquals("SB", exchange.getMessage().getHeader(NormalizarEvento.DESTINO));
        assertEquals(new EventoCanonico.Academico(ID, 3, "Ana", "Clara de Souza",
                EventoCanonico.SituacaoAcademica.ATIVO), exchange.getMessage().getBody());
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRANCADA", "CANCELADA"})
    void mapeiaInativoEPreservaNomeUnico(String vinculo) throws Exception {
        processar("SGA", "VINCULO_ATUALIZADO", "1",
                """
                {"nomeCompleto":"Ana","vinculo":"%s"}
                """.formatted(vinculo));
        assertEquals(new EventoCanonico.Academico(ID, 1, "Ana", "",
                EventoCanonico.SituacaoAcademica.INATIVO), exchange.getMessage().getBody());
    }

    @Test
    void traduzEventoDaBiblioteca() throws Exception {
        processar("SB", "BIBLIOTECA_ATUALIZADA", "4", """
                {"statusBiblioteca":"EM_ABERTO"}
                """);
        assertEquals("SGA", exchange.getMessage().getHeader(NormalizarEvento.DESTINO));
        assertEquals(new EventoCanonico.Biblioteca(ID, 4, EventoCanonico.StatusBiblioteca.EM_ABERTO),
                exchange.getMessage().getBody());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1.5", "-1", "\"2\"", "9223372036854775808"})
    void rejeitaVersaoInvalida(String versao) {
        assertThrows(IllegalArgumentException.class, () ->
                processar("SB", "BIBLIOTECA_ATUALIZADA", versao, """
                        {"statusBiblioteca":"QUITADO"}
                        """));
    }

    @Test
    void rejeitaTipoDaBibliotecaPublicadoComoSga() {
        assertThrows(IllegalArgumentException.class, () ->
                processar("SGA", "BIBLIOTECA_ATUALIZADA", "1", """
                        {"statusBiblioteca":"QUITADO"}
                        """));
    }

    private void processar(String origem, String tipo, String versao, String dados) throws Exception {
        exchange.getMessage().setBody("""
                {"schemaVersion":1,"origem":"%s","tipo":"%s","idCanonico":"%s","versao":%s,"dados":%s}
                """.formatted(origem, tipo, ID, versao, dados));
        normalizador.process(exchange);
    }
}
