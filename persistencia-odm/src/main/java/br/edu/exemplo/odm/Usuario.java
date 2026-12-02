package br.edu.exemplo.odm;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("usuarios")
record Usuario(@Id ObjectId id, @Indexed(unique = true) String idCanonico, Nome nome,
               SituacaoMatricula situacaoMatricula, StatusBiblioteca statusBiblioteca,
               long versaoAcademica, long versaoBiblioteca) {
    record Nome(String prenome, String sobrenome) {}
    enum SituacaoMatricula { ATIVO, INATIVO }
    enum StatusBiblioteca { QUITADO, EM_ABERTO }
}
