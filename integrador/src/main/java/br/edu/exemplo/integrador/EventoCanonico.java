package br.edu.exemplo.integrador;

import java.util.UUID;

sealed interface EventoCanonico {
    UUID idCanonico();
    long versao();

    record Academico(UUID idCanonico, long versao, String prenome, String sobrenome,
                     SituacaoAcademica situacaoAcademica) implements EventoCanonico {}

    record Biblioteca(UUID idCanonico, long versao, StatusBiblioteca statusBiblioteca)
            implements EventoCanonico {}

    enum SituacaoAcademica { ATIVO, INATIVO }
    enum StatusBiblioteca { QUITADO, EM_ABERTO }
}
