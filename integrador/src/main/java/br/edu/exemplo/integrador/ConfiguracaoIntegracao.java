package br.edu.exemplo.integrador;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.impl.DefaultCamelContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Configuration(proxyBeanMethods = false)
class ConfiguracaoIntegracao {
    @Bean(initMethod = "start", destroyMethod = "stop")
    CamelContext camelContext(RotasIntegracao rotas) throws Exception {
        CamelContext camel = new DefaultCamelContext();
        camel.addRoutes(rotas);
        return camel;
    }

    @Bean(destroyMethod = "stop")
    ProducerTemplate producerTemplate(CamelContext camel) {
        return camel.createProducerTemplate();
    }

    @Bean
    RedisMessageListenerContainer assinante(RedisConnectionFactory connectionFactory,
                                            ProducerTemplate camel,
                                            @Value("${integracao.canal}") String canal) {
        var listener = new RedisMessageListenerContainer();
        listener.setConnectionFactory(connectionFactory);
        listener.addMessageListener((mensagem, padrao) -> camel.sendBody("direct:crud",
                new String(mensagem.getBody(), StandardCharsets.UTF_8)), new ChannelTopic(canal));
        return listener;
    }

    @Bean
    RestClientCustomizer configurarTimeoutHttp() {
        return builder -> {
            var factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofSeconds(2));
            factory.setReadTimeout(Duration.ofSeconds(3));
            builder.requestFactory(factory);
        };
    }

    @Bean
    ApplicationRunner manterProcessoAtivo() {
        return args -> new CountDownLatch(1).await();
    }
}
