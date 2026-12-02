package br.edu.exemplo.orm;

import com.j256.ormlite.field.DatabaseField;
import com.j256.ormlite.table.DatabaseTable;

@DatabaseTable(tableName = "estudantes")
public class Estudante {
    @DatabaseField(generatedId = true)
    int id;

    @DatabaseField(columnName = "id_canonico", unique = true, canBeNull = false)
    String idCanonico;

    @DatabaseField(columnName = "nome_completo", canBeNull = false)
    String nomeCompleto;

    @DatabaseField(columnName = "vinculo_academico", canBeNull = false)
    Vinculo vinculo;

    @DatabaseField(columnName = "status_biblioteca", canBeNull = false)
    StatusBiblioteca statusBiblioteca = StatusBiblioteca.QUITADO;

    @DatabaseField(columnName = "versao_academica", canBeNull = false)
    long versaoAcademica;

    @DatabaseField(columnName = "versao_biblioteca", canBeNull = false)
    long versaoBiblioteca;

    public Estudante() {
        // Construtor usado pelo ORMLite para hidratar a entidade.
    }

    public enum Vinculo { ATIVA, TRANCADA, CANCELADA }
    public enum StatusBiblioteca { QUITADO, EM_ABERTO }
}
