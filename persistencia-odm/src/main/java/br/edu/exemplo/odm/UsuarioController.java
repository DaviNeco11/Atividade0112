package br.edu.exemplo.odm;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class UsuarioController {
    private final UsuarioStore store;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final String canal;

    UsuarioController(UsuarioStore store, StringRedisTemplate redis, ObjectMapper json,
                     @Value("${integracao.canal}") String canal) {
        this.store = store;
        this.redis = redis;
        this.json = json;
        this.canal = canal;
    }

    @GetMapping("/usuarios/{id}")
    UsuarioView buscar(@PathVariable UUID id) {
        return UsuarioView.de(store.buscar(id));
    }

    @PutMapping("/usuarios/{id}/biblioteca")
    UsuarioView salvarBiblioteca(@PathVariable UUID id, @Valid @RequestBody DadosBiblioteca dados)
            throws JsonProcessingException {
        Usuario salvo = store.salvarBiblioteca(id, dados.statusBiblioteca());
        Map<String, Object> evento = Map.of(
                "schemaVersion", 1, "origem", "SB", "tipo", "BIBLIOTECA_ATUALIZADA",
                "idCanonico", id, "versao", salvo.versaoBiblioteca(), "dados", dados);
        publicar(json.writeValueAsString(evento));
        return UsuarioView.de(salvo);
    }

    @PutMapping("/interno/usuarios/{id}/academico")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void aplicarAcademico(@PathVariable UUID id, @Valid @RequestBody ProjecaoAcademica dados) {
        store.aplicarAcademico(id, new Usuario.Nome(dados.prenome(), dados.sobrenome()),
                dados.situacaoMatricula(), dados.versao());
    }

    private void publicar(String evento) {
        try {
            if (redis.convertAndSend(canal, evento) == 0) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Salvo no MongoDB. Sem assinante Redis. Repita a mesma operação após iniciar o integrador.");
            }
        } catch (DataAccessException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Salvo no MongoDB. Redis indisponível. Repita a mesma operação após recuperar o Redis.", e);
        }
    }

    record DadosBiblioteca(@NotNull Usuario.StatusBiblioteca statusBiblioteca) {}

    record ProjecaoAcademica(@NotBlank @Size(max = 160) String prenome,
                            @NotNull @Size(max = 160) String sobrenome,
                            @NotNull Usuario.SituacaoMatricula situacaoMatricula,
                            @Positive long versao) {}

    record UsuarioView(String idLocal, String idCanonico, Usuario.Nome nome,
                       Usuario.SituacaoMatricula situacaoMatricula, Usuario.StatusBiblioteca statusBiblioteca,
                       long versaoAcademica, long versaoBiblioteca) {
        static UsuarioView de(Usuario usuario) {
            return new UsuarioView(usuario.id().toHexString(), usuario.idCanonico(), usuario.nome(),
                    usuario.situacaoMatricula(), usuario.statusBiblioteca(), usuario.versaoAcademica(),
                    usuario.versaoBiblioteca());
        }
    }
}
