package br.edu.exemplo.integrador;

import java.util.UUID;

import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

@Component
class RotasIntegracao extends RouteBuilder {
    private final NormalizarEvento normalizador;
    private final RestClient sga;
    private final RestClient sb;

    RotasIntegracao(NormalizarEvento normalizador, RestClient.Builder builder,
                   @Value("${integracao.sga-url}") String sgaUrl,
                   @Value("${integracao.sb-url}") String sbUrl) {
        this.normalizador = normalizador;
        sga = builder.clone().baseUrl(sgaUrl).build();
        sb = builder.clone().baseUrl(sbUrl).build();
    }

    @Override
    public void configure() {
        onException(ResourceAccessException.class, HttpServerErrorException.class)
                .maximumRedeliveries(2)
                .redeliveryDelay(500)
                .retryAttemptedLogLevel(LoggingLevel.WARN);

        from("direct:crud").routeId("receber-evento-redis")
                .process(normalizador)
                .choice()
                    .when(header(NormalizarEvento.DESTINO).isEqualTo("SB"))
                        .to("direct:projetar-no-odm")
                    .otherwise()
                        .to("direct:projetar-no-orm")
                .end();

        from("direct:projetar-no-odm").routeId("sga-para-biblioteca")
                .process(exchange -> {
                    var evento = exchange.getMessage().getBody(EventoCanonico.Academico.class);
                    var projecao = new ProjecaoAcademica(evento.prenome(), evento.sobrenome(),
                            evento.situacaoAcademica(), evento.versao());
                    gravar(sb, "/interno/usuarios/{id}/academico", evento.idCanonico(), projecao);
                    exchange.getMessage().setHeader("idCanonico", evento.idCanonico());
                })
                .log("Projeção acadêmica processada no ODM: ${header.idCanonico}");

        from("direct:projetar-no-orm").routeId("biblioteca-para-sga")
                .process(exchange -> {
                    var evento = exchange.getMessage().getBody(EventoCanonico.Biblioteca.class);
                    var projecao = new ProjecaoBiblioteca(evento.statusBiblioteca(), evento.versao());
                    gravar(sga, "/interno/estudantes/{id}/biblioteca", evento.idCanonico(), projecao);
                    exchange.getMessage().setHeader("idCanonico", evento.idCanonico());
                })
                .log("Projeção de biblioteca processada no ORM: ${header.idCanonico}");
    }

    private static void gravar(RestClient destino, String caminho, UUID id, Object projecao) {
        destino.put().uri(caminho, id).body(projecao).retrieve().toBodilessEntity();
    }

    record ProjecaoAcademica(String prenome, String sobrenome,
                            EventoCanonico.SituacaoAcademica situacaoMatricula, long versao) {}

    record ProjecaoBiblioteca(EventoCanonico.StatusBiblioteca statusBiblioteca, long versao) {}
}
