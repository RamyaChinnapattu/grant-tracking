package com.grantora.bootstrap;

import com.grantora.entity.Role;
import com.grantora.entity.User;
import com.grantora.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminBootstrapRunnerTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private AdminBootstrapRunner runner;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        runner = new AdminBootstrapRunner(userRepository, passwordEncoder);
    }

    @Test
    void run_skipsWithoutCallingFindAllWhenAdminAlreadyExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        runner.run(new DefaultApplicationArguments());

        verify(userRepository).existsByRole(Role.ADMIN);
        verify(userRepository, never()).findAll();
        verify(userRepository, never()).save(any());
    }

    @Test
    void run_createsAdminWhenNoneExistsAndConfigIsValid() {
        ReflectionTestUtils.setField(runner, "adminName", "System Admin");
        ReflectionTestUtils.setField(runner, "adminEmail", "Admin@Grantora.gov.in ");
        ReflectionTestUtils.setField(runner, "adminPassword", "StrongPass123!");

        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(userRepository.existsByEmail("admin@grantora.gov.in")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("encoded-pass");

        runner.run(new DefaultApplicationArguments());

        verify(userRepository).save(argThat(user -> {
            assertEquals("System Admin", user.getFullName());
            assertEquals("admin@grantora.gov.in", user.getEmail());
            assertEquals("encoded-pass", user.getPassword());
            assertEquals(Role.ADMIN, user.getRole());
            assertTrue(user.getActive());
            return true;
        }));
    }

    @Test
    void run_skipsWhenAdminEmailAlreadyExists() {
        ReflectionTestUtils.setField(runner, "adminName", "System Admin");
        ReflectionTestUtils.setField(runner, "adminEmail", "existing@grantora.gov.in");
        ReflectionTestUtils.setField(runner, "adminPassword", "StrongPass123!");

        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(userRepository.existsByEmail("existing@grantora.gov.in")).thenReturn(true);

        runner.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }
}
