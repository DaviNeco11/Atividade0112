package br.edu.exemplo.orm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;

import com.j256.ormlite.dao.Dao;
import com.j256.ormlite.dao.DaoManager;
import com.j256.ormlite.jdbc.JdbcConnectionSource;
import com.j256.ormlite.table.TableUtils;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
class EstudanteStore {
    private final JdbcConnectionSource connection;
    private final Dao<Estudante, Integer> estudantes;

    EstudanteStore(@Value("${orm.sqlite}") String arquivo) throws IOException, SQLException {
        Path caminho = Path.of(arquivo).toAbsolutePath();
        Files.createDirectories(caminho.getParent());
        connection = new JdbcConnectionSource("jdbc:sqlite:" + caminho);
        TableUtils.createTableIfNotExists(connection, Estudante.class);
        estudantes = DaoManager.createDao(connection, Estudante.class);
    }

    synchronized Estudante salvarAcademico(UUID id, String nome, Estudante.Vinculo vinculo)
            throws SQLException {
        Estudante estudante = localizar(id);
        boolean novo = estudante == null;
        if (novo) {
            estudante = new Estudante();
            estudante.idCanonico = id.toString();
        }
        estudante.nomeCompleto = nome.strip();
        estudante.vinculo = vinculo;
        estudante.versaoAcademica++;
        if (novo) {
            estudantes.create(estudante);
        } else {
            estudantes.update(estudante);
        }
        return estudante;
    }

    synchronized Estudante buscar(UUID id) throws SQLException {
        Estudante estudante = localizar(id);
        if (estudante == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Estudante inexistente");
        }
        return estudante;
    }

    synchronized void aplicarBiblioteca(UUID id, Estudante.StatusBiblioteca status, long versao)
            throws SQLException {
        Estudante estudante = buscar(id);
        if (versao > estudante.versaoBiblioteca) {
            estudante.statusBiblioteca = status;
            estudante.versaoBiblioteca = versao;
            estudantes.update(estudante);
        }
    }

    private Estudante localizar(UUID id) throws SQLException {
        return estudantes.queryForEq("id_canonico", id.toString()).stream().findFirst().orElse(null);
    }

    @PreDestroy
    void fechar() throws Exception {
        connection.close();
    }
}
