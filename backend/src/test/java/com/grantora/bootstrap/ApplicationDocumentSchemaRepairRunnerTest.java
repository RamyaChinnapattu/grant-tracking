package com.grantora.bootstrap;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ApplicationDocumentSchemaRepairRunnerTest {

    @Test
    void run_dropsLegacyApplicationsForeignKeyAndRelaxesDocumentNameColumn() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .thenReturn(List.of("application_documents_ibfk_1"));

        Map<String, Object> docNameCol = new HashMap<>();
        docNameCol.put("IS_NULLABLE", "NO");
        docNameCol.put("COLUMN_DEFAULT", null);
        docNameCol.put("DATA_TYPE", "varchar");

        when(jdbcTemplate.queryForList(anyString(), eq("document_name")))
                .thenReturn(List.of(docNameCol));

        ApplicationDocumentSchemaRepairRunner runner = new ApplicationDocumentSchemaRepairRunner(jdbcTemplate);
        runner.run(new DefaultApplicationArguments());

        verify(jdbcTemplate).execute("ALTER TABLE application_documents DROP FOREIGN KEY `application_documents_ibfk_1`");
        verify(jdbcTemplate).execute("ALTER TABLE application_documents MODIFY COLUMN `document_name` VARCHAR(200) NULL DEFAULT NULL");
    }

    @Test
    void run_noOpsWhenSchemaAlreadyClean() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .thenReturn(List.of());

        Map<String, Object> docNameCol = new HashMap<>();
        docNameCol.put("IS_NULLABLE", "YES");
        docNameCol.put("COLUMN_DEFAULT", null);
        docNameCol.put("DATA_TYPE", "varchar");

        when(jdbcTemplate.queryForList(anyString(), eq("document_name")))
                .thenReturn(List.of(docNameCol));

        ApplicationDocumentSchemaRepairRunner runner = new ApplicationDocumentSchemaRepairRunner(jdbcTemplate);
        runner.run(new DefaultApplicationArguments());

        verify(jdbcTemplate, never()).execute(anyString());
    }
}
