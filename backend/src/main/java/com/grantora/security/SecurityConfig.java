package com.grantora.security;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))

                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())

                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(contentType -> {}))

                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, authException) -> response.setStatus(
                                HttpServletResponse.SC_UNAUTHORIZED)))

                .sessionManagement(session -> session.sessionCreationPolicy(
                        SessionCreationPolicy.STATELESS))

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/api/health").permitAll()
                        .requestMatchers(
                                "/api/auth/**",
                                "/error")
                        .permitAll()

                        .requestMatchers(HttpMethod.GET, "/api/schemes", "/api/schemes/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/geo/states", "/api/geo/states/*/districts").permitAll()
                        .requestMatchers("/api/geo/admin/**").hasRole("ADMIN")

                        .requestMatchers("/api/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/audit/**").hasRole("ADMIN")
                        .requestMatchers("/api/admin/email-notifications/**").hasRole("ADMIN")
                        .requestMatchers("/api/admin/analytics/**").hasRole("ADMIN")

                        .requestMatchers("/api/applications/me").hasRole("BENEFICIARY")
                        .requestMatchers("/api/applications/admin").hasRole("ADMIN")
                        .requestMatchers("/api/applications/verification/unassigned",
                                "/api/applications/verification/auto-route-unassigned").hasRole("ADMIN")
                        .requestMatchers("/api/applications/disbursement/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/applications/*/submit")
                        .hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.POST, "/api/applications/*/withdraw")
                        .hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.DELETE, "/api/applications/*")
                        .hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.POST, "/api/applications/*/decision")
                        .hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.POST, "/api/applications/*/escalate")
                        .hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.POST, "/api/applications/*/assignment")
                        .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/applications/*/documents")
                        .hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.PATCH, "/api/applications/**")
                        .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/applications/**")
                        .hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.PUT, "/api/applications/**")
                        .hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.GET, "/api/applications")
                        .hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.GET, "/api/applications/**")
                        .hasAnyRole("ADMIN", "OFFICER", "BENEFICIARY")
                        .requestMatchers("/api/applications/**").hasRole("ADMIN")

                        .requestMatchers(HttpMethod.POST, "/api/schemes/*/check-eligibility", "/api/schemes/*/evaluate-eligibility")
                        .hasAnyRole("BENEFICIARY", "ADMIN", "OFFICER")
                        .requestMatchers("/api/schemes/**").hasRole("ADMIN")

                        .requestMatchers(HttpMethod.GET, "/api/beneficiaries/me").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.POST, "/api/beneficiaries").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.PUT, "/api/beneficiaries/me").hasRole("BENEFICIARY")
                        .requestMatchers("/api/beneficiaries/**").hasRole("ADMIN")

                        .requestMatchers("/api/verification/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/workflow/deadlines").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.PUT, "/api/workflow/deadlines").hasRole("ADMIN")
                        .requestMatchers("/api/workflow/escalations/**").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers("/api/workflow/notifications/**").authenticated()

                        .requestMatchers(HttpMethod.GET, "/api/compliance/requirements").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/compliance/requirements").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/compliance/requirements/*/deactivate").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/compliance/mine").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.POST, "/api/compliance/submissions/*").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.GET, "/api/compliance/review-queue", "/api/compliance/non-compliances").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.PATCH, "/api/compliance/submissions/*/review").hasRole("OFFICER")
                        .requestMatchers(HttpMethod.PATCH, "/api/compliance/non-compliances/*").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.PATCH, "/api/compliance/submissions/*/waive").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/compliance/submissions/*/reopen").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/compliance/submissions/*/document").hasAnyRole("ADMIN", "OFFICER", "BENEFICIARY")
                        .requestMatchers("/api/compliance/**").authenticated()

                        .requestMatchers(HttpMethod.GET, "/api/fund-analytics/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/reports/milestone-3/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/milestone-3/admin-dashboard").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/milestone-3/assigned-milestones").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers("/api/milestone-3/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/utilization/mine").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.POST, "/api/utilization", "/api/utilization/submit-with-document").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.PUT, "/api/utilization/*", "/api/utilization/*/resubmit-with-document").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.GET, "/api/utilization/review-queue").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.PATCH, "/api/utilization/*/review").hasRole("OFFICER")
                        .requestMatchers(HttpMethod.GET, "/api/utilization/*/document").hasAnyRole("ADMIN", "OFFICER", "BENEFICIARY")
                        .requestMatchers("/api/utilization/**").authenticated()

                        .requestMatchers(HttpMethod.POST, "/api/disbursements/plans").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/disbursements/plans/*/amend").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/disbursements/milestones/*/compliance").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/disbursements/plans/*/deactivate").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/plans/mine").hasRole("BENEFICIARY")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/finance-dashboard").hasAnyAuthority("ROLE_ADMIN", "LEVEL_FINANCE")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/batches/**").hasAnyAuthority("ROLE_ADMIN", "LEVEL_FINANCE")
                        .requestMatchers(HttpMethod.POST, "/api/disbursements/batches/**").hasAuthority("LEVEL_FINANCE")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/plans/**").hasAnyAuthority("ROLE_ADMIN", "LEVEL_FINANCE")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/compliance/*/document").hasAnyRole("ADMIN", "OFFICER", "BENEFICIARY")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/compliances", "/api/disbursements/milestones", "/api/disbursements/milestones/*/compliances").hasAnyAuthority("ROLE_ADMIN", "LEVEL_FINANCE")
                        .requestMatchers(HttpMethod.POST, "/api/disbursements/installments/*/disburse").hasAuthority("LEVEL_FINANCE")
                        .requestMatchers(HttpMethod.PUT, "/api/disbursements/reminders/config").hasRole("ADMIN")
                        .requestMatchers("/api/disbursements/eligible-applications").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/fund-utilization").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/regional-analytics").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.PATCH, "/api/disbursements/milestones/*/progress").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.POST, "/api/disbursements/compliance/*/verify").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers(HttpMethod.GET, "/api/disbursements/**").hasAnyRole("ADMIN", "OFFICER")
                        .requestMatchers("/api/disbursements/**").authenticated()

                        .anyRequest().authenticated())

                .addFilterBefore(
                        jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOriginPatterns(
                List.of("http://localhost:*", "http://127.0.0.1:*"));

        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));

        configuration.setAllowedHeaders(
                List.of("Authorization", "Content-Type", "Accept", "Origin", "X-Requested-With"));

        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(JwtAuthenticationFilter filter) {

        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);

        registration.setEnabled(false);

        return registration;
    }
}
