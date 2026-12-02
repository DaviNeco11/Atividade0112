package br.edu.exemplo.orm;

import java.sql.SQLException;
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
class EstudanteController {
    private final EstudanteStore store;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final String canal;

    EstudanteController(EstudanteStore store, StringRedisTemplate redis, ObjectMapper json,
                       @Value("${integracao.canal}") String canal) {
        this.store = store;
        this.redis = redis;
        this.json = json;
        this.canal = canal;
    }

    @GetMapping("/estudantes/{id}")
    EstudanteView buscar(@PathVariable UUID id) throws SQLException {
        return EstudanteView.de(store.buscar(id));
    }

    @PutMapping("/estudantes/{id}")
    EstudanteView salvar(@PathVariable UUID id, @Valid @RequestBody DadosAcademicos dados)
            throws SQLException, JsonProcessingException {
        Estudante salvo = store.salvarAcademico(id, dados.nomeCompleto(), dados.vinculo());
        Map<String, Object> evento = Map.of(
                "schemaVersion", 1, "origem", "SGA", "tipo", "VINCULO_ATUALIZADO",
                "idCanonico", id, "versao", salvo.versaoAcademica,
                "dados", new DadosAcademicos(salvo.nomeCompleto, salvo.vinculo));
        publicar(json.writeValueAsString(evento));
        return EstudanteView.de(salvo);
    }

    @PutMapping("/interno/estudantes/{id}/biblioteca")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void aplicarBiblioteca(@PathVariable UUID id, @Valid @RequestBody ProjecaoBiblioteca dados)
            throws SQLException {
        store.aplicarBiblioteca(id, dados.statusBiblioteca(), dados.versao());
    }

    private void publicar(String evento) {
        try {
            if (redis.convertAndSend(canal, evento) == 0) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Salvo no SQLite. Sem assinante Redis. Repita a mesma operação após iniciar o integrador.");
            }
        } catch (DataAccessException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Salvo no SQLite. Redis indisponível. Repita a mesma operação após recuperar o Redis.", e);
        }
    }

    record DadosAcademicos(@NotBlank @Size(max = 160) String nomeCompleto,
                           @NotNull Estudante.Vinculo vinculo) {}

    record ProjecaoBiblioteca(@NotNull Estudante.StatusBiblioteca statusBiblioteca,
                             @Positive long versao) {}

    record EstudanteView(int idLocal, String idCanonico, String nomeCompleto, Estudante.Vinculo vinculo,
                         Estudante.StatusBiblioteca statusBiblioteca, long versaoAcademica,
                         long versaoBiblioteca) {
        static EstudanteView de(Estudante estudante) {
            return new EstudanteView(estudante.id, estudante.idCanonico, estudante.nomeCompleto,
                    estudante.vinculo, estudante.statusBiblioteca, estudante.versaoAcademica,
                    estudante.versaoBiblioteca);
        }
    }
}
