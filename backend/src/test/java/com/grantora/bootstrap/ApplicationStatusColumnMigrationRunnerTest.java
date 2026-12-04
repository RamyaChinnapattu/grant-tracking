package com.grantora.bootstrap;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ApplicationStatusColumnMigrationRunnerTest {

    @Test
    void run_widensStatusColumnsNarrowerThan40() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForList(anyString(), eq("grant_applications"), eq("status")))
                .thenReturn(List.of(Map.of("DATA_TYPE", "varchar", "CHARACTER_MAXIMUM_LENGTH", 20L)));
        when(jdbcTemplate.queryForList(anyString(), eq("grant_application_status_history"), eq("from_status")))
                .thenReturn(List.of(Map.of("DATA_TYPE", "varchar", "CHARACTER_MAXIMUM_LENGTH", 30L)));
        when(jdbcTemplate.queryForList(anyString(), eq("grant_application_status_history"), eq("to_status")))
                .thenReturn(List.of(Map.of("DATA_TYPE", "varchar", "CHARACTER_MAXIMUM_LENGTH", 40L)));
        when(jdbcTemplate.queryForList(anyString(), eq("application_verification_history"), eq("previous_status")))
                .thenReturn(List.of());
        when(jdbcTemplate.queryForList(anyString(), eq("application_verification_history"), eq("new_status")))
                .thenReturn(List.of());

        ApplicationStatusColumnMigrationRunner runner = new ApplicationStatusColumnMigrationRunner(jdbcTemplate);
        runner.run(new DefaultApplicationArguments());

        verify(jdbcTemplate).execute("ALTER TABLE grant_applications MODIFY COLUMN status VARCHAR(40) NOT NULL");
        verify(jdbcTemplate).execute("ALTER TABLE grant_application_status_history MODIFY COLUMN from_status VARCHAR(40) NULL");
        verify(jdbcTemplate, times(2)).execute(anyString());
    }
}
