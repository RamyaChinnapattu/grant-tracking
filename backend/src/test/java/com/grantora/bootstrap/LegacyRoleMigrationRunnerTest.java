package com.grantora.bootstrap;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class LegacyRoleMigrationRunnerTest {

    @Test
    void run_skipsWhenUsersTableDoesNotExist() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class))).thenReturn(0);

        LegacyRoleMigrationRunner runner = new LegacyRoleMigrationRunner(jdbcTemplate);
        runner.run(new DefaultApplicationArguments());

        verify(jdbcTemplate, never()).update(anyString());
    }

    @Test
    void run_executesIdempotentRoleNormalizationWhenUsersTableExists() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class))).thenReturn(1);
        when(jdbcTemplate.update(anyString())).thenReturn(3, 0, 0);

        LegacyRoleMigrationRunner runner = new LegacyRoleMigrationRunner(jdbcTemplate);
        runner.run(new DefaultApplicationArguments());

        verify(jdbcTemplate, times(3)).update(anyString());
    }
}
