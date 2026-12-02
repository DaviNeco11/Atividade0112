package br.edu.exemplo.odm;

import java.util.UUID;

import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
class UsuarioStore {
    private final MongoTemplate mongo;

    UsuarioStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    Usuario buscar(UUID id) {
        return exigirUsuario(mongo.findOne(porIdCanonico(id), Usuario.class));
    }

    Usuario salvarBiblioteca(UUID id, Usuario.StatusBiblioteca status) {
        Update mudanca = new Update().set("statusBiblioteca", status).inc("versaoBiblioteca", 1);
        return exigirUsuario(mongo.findAndModify(porIdCanonico(id), mudanca,
                FindAndModifyOptions.options().returnNew(true), Usuario.class));
    }

    synchronized void aplicarAcademico(UUID id, Usuario.Nome nome,
                                        Usuario.SituacaoMatricula situacao, long versao) {
        Query criterio = porIdCanonico(id);
        Usuario atual = mongo.findOne(criterio, Usuario.class);
        if (atual == null || versao > atual.versaoAcademica()) {
            Update mudanca = new Update()
                    .set("nome", nome)
                    .set("situacaoMatricula", situacao)
                    .set("versaoAcademica", versao)
                    .setOnInsert("statusBiblioteca", Usuario.StatusBiblioteca.QUITADO)
                    .setOnInsert("versaoBiblioteca", 0L);
            mongo.upsert(criterio, mudanca, Usuario.class);
        }
    }

    private static Query porIdCanonico(UUID id) {
        return Query.query(Criteria.where("idCanonico").is(id.toString()));
    }

    private static Usuario exigirUsuario(Usuario usuario) {
        if (usuario == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Usuário inexistente. Aguarde a sincronização do cadastro acadêmico.");
        }
        return usuario;
    }
}
