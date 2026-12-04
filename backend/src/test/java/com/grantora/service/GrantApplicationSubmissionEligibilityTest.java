package com.grantora.service;

import com.grantora.dto.EligibilityEvaluationResult;
import com.grantora.dto.GrantApplicationRequest;
import com.grantora.dto.GrantApplicationUpdateRequest;
import com.grantora.entity.Beneficiary;
import com.grantora.entity.GrantApplication;
import com.grantora.entity.GrantApplicationStatus;
import com.grantora.entity.Scheme;
import com.grantora.entity.User;
import com.grantora.entity.VerificationStage;
import com.grantora.repository.ApplicationDocumentRepository;
import com.grantora.repository.ApplicationVerificationRepository;
import com.grantora.repository.BeneficiaryRepository;
import com.grantora.repository.GrantApplicationRepository;
import com.grantora.repository.GrantApplicationStatusHistoryRepository;
import com.grantora.repository.SchemeRepository;
import com.grantora.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GrantApplicationSubmissionEligibilityTest {

    private GrantApplicationRepository applicationRepository;
    private BeneficiaryRepository beneficiaryRepository;
    private SchemeRepository schemeRepository;
    private EligibilityScoringService eligibilityScoringService;
    private VerificationWorkflowService verificationWorkflowService;
    private ApplicationDocumentRepository documentRepository;
    private UserRepository userRepository;
    private Beneficiary beneficiary;
    private Scheme scheme;
    private User beneficiaryUser;
    private GrantApplication application;
    private GrantApplicationService applicationService;

    @BeforeEach
    void setUp() throws Exception {
        applicationRepository = mock(GrantApplicationRepository.class);
        GrantApplicationStatusHistoryRepository statusHistoryRepository =
                mock(GrantApplicationStatusHistoryRepository.class);
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        schemeRepository = mock(SchemeRepository.class);
        eligibilityScoringService = mock(EligibilityScoringService.class);
        verificationWorkflowService = mock(VerificationWorkflowService.class);
        ApplicationVerificationRepository verificationRepository =
                mock(ApplicationVerificationRepository.class);
        documentRepository = mock(ApplicationDocumentRepository.class);
        userRepository = mock(UserRepository.class);

        applicationService = new GrantApplicationService(
                applicationRepository,
                statusHistoryRepository,
                beneficiaryRepository,
                schemeRepository,
                eligibilityScoringService,
                verificationWorkflowService,
                verificationRepository,
                documentRepository,
                userRepository);

        beneficiaryUser = new User();
        beneficiaryUser.setEmail("beneficiary@test.local");
        beneficiaryUser.setFullName("Test Beneficiary");
        beneficiary = new Beneficiary();
        setId(beneficiary, 7L);
        beneficiary.setUser(beneficiaryUser);
        scheme = new Scheme();
        setId(scheme, 9L);
        scheme.setSchemeName("Education Grant");
        scheme.setStatus("ACTIVE");
        scheme.setEligibilityQuestions(List.of());

        application = new GrantApplication();
        setId(application, 42L);
        application.setBeneficiary(beneficiary);
        application.setScheme(scheme);
        application.setApplicationDetails("Application details");
        application.setRequestedAmount(new BigDecimal("5000.00"));
        application.setStatus(GrantApplicationStatus.DRAFT);
        application.setEligibilityAnswers(List.of());
        when(applicationRepository.findByIdForUpdate(42L))
                .thenReturn(Optional.of(application));
        when(applicationRepository.saveAndFlush(any(GrantApplication.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(beneficiaryRepository.findByUser_Email("beneficiary@test.local"))
                .thenReturn(Optional.of(beneficiary));
        when(schemeRepository.findById(9L))
                .thenReturn(Optional.of(scheme));
        when(userRepository.findByEmail("beneficiary@test.local"))
                .thenReturn(Optional.of(beneficiaryUser));
        when(documentRepository.countByApplication_Id(42L)).thenReturn(1L);
    }

    @Test
    void draftSelectionSavesDraftWithoutInitiatingEligibilityOrVerification() {
        var answers = List.of(new com.grantora.dto.EligibilityAnswer(101L, "YES"));
        var q = new com.grantora.entity.SchemeEligibilityQuestion();
        try {
            setId(q, 101L);
        } catch (Exception ignored) {}
        q.setQuestionText("Do you qualify?");
        q.setQuestionType("YES_NO");
        q.setRequired(true);
        q.setMaximumPoints(BigDecimal.valueOf(100));
        q.setAnswerOptions(List.of(
                new com.grantora.entity.SchemeEligibilityQuestion.AnswerOption("YES", "Yes", BigDecimal.valueOf(100), true),
                new com.grantora.entity.SchemeEligibilityQuestion.AnswerOption("NO", "No", BigDecimal.ZERO, false)));
        scheme.setEligibilityQuestions(List.of(q));

        var request = new GrantApplicationRequest(
                9L, "Draft details", new BigDecimal("5000.00"), answers, "DRAFT");

        var response = applicationService.createApplication("beneficiary@test.local", request);

        assertEquals(GrantApplicationStatus.DRAFT, response.status());
        assertEquals(answers, response.eligibilityAnswers());
        assertNull(response.eligibilityEvaluation());
        assertNull(response.workflowStage());
        verifyNoInteractions(eligibilityScoringService);
        verify(verificationWorkflowService, never()).submit(any(), any());
    }

    @Test
    void draftUpdateDoesNotInitiateEligibilityOrVerification() {
        var request = new GrantApplicationUpdateRequest(
                "Updated draft details", new BigDecimal("4500.00"), List.of(), "DRAFT");

        var response = applicationService.updateDraft(42L, "beneficiary@test.local", request);

        assertEquals(GrantApplicationStatus.DRAFT, response.status());
        assertNull(response.eligibilityEvaluation());
        verifyNoInteractions(eligibilityScoringService);
        verify(verificationWorkflowService, never()).submit(any(), any());
    }

    @Test
    void activeSelectionPassesEligibilityAndTransitionsToReadyForVerification() {
        when(eligibilityScoringService.evaluate(any(), any(), any(), any()))
                .thenReturn(evaluation("ELIGIBLE"));
        when(verificationWorkflowService.submit(any(), any())).thenAnswer(invocation -> {
            GrantApplication app = invocation.getArgument(0);
            app.setStatus(GrantApplicationStatus.READY_FOR_VERIFICATION);
            app.setWorkflowStage(VerificationStage.FIELD);
            return app;
        });

        var request = new GrantApplicationUpdateRequest(
                "Complete application details", new BigDecimal("5000.00"), List.of(), "ACTIVE");

        var response = applicationService.updateDraft(42L, "beneficiary@test.local", request);

        assertEquals(GrantApplicationStatus.READY_FOR_VERIFICATION, response.status());
        assertEquals("FIELD", response.workflowStage());
        verify(eligibilityScoringService).evaluate(any(), any(), any(), any());
        verify(verificationWorkflowService).submit(application, "beneficiary@test.local");
    }

    @Test
    void beneficiaryCannotManuallyBypassEligibilityWithVerificationStatus() {
        var request = new GrantApplicationRequest(
                9L, "Bypass attempt", new BigDecimal("5000.00"), List.of(), "READY_FOR_VERIFICATION");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> applicationService.createApplication("beneficiary@test.local", request));

        assertEquals(403, exception.getStatusCode().value());
        verify(applicationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(eligibilityScoringService);
        verify(verificationWorkflowService, never()).submit(any(), any());
    }

    @Test
    void ineligibleApplicationCannotEnterVerification() {
        when(eligibilityScoringService.evaluate(any(), any(), any(), any()))
                .thenReturn(evaluation("INELIGIBLE"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> applicationService.submitDraft(42L, "beneficiary@test.local"));

        assertEquals(422, exception.getStatusCode().value());
        assertEquals(GrantApplicationStatus.DRAFT, application.getStatus());
        assertEquals("INELIGIBLE", application.getEligibilityEvaluation().eligibilityStatus());
        verify(verificationWorkflowService, never()).submit(any(), any());
    }

    @Test
    void applicationNeedingMoreInformationCannotEnterVerification() {
        var historyRepo = mock(com.grantora.repository.EligibilityEvaluationHistoryRepository.class);
        applicationService.setEvaluationHistoryRepository(historyRepo);

        when(eligibilityScoringService.evaluate(any(), any(), any(), any()))
                .thenReturn(evaluation("NEEDS_MORE_INFORMATION"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> applicationService.submitDraft(42L, "beneficiary@test.local"));

        assertEquals(422, exception.getStatusCode().value());
        assertEquals(GrantApplicationStatus.DRAFT, application.getStatus());
        assertEquals("NEEDS_MORE_INFORMATION", application.getEligibilityEvaluation().eligibilityStatus());
        verify(historyRepo).save(any(com.grantora.entity.EligibilityEvaluationHistory.class));
        verify(verificationWorkflowService, never()).submit(any(), any());
    }

    @Test
    void updateDraftWithActiveStatusHasNoRollbackForResponseStatusException() throws Exception {
        var method = GrantApplicationService.class.getMethod(
                "updateDraft", Long.class, String.class, GrantApplicationUpdateRequest.class);
        var transactional = method.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertEquals(1, transactional.noRollbackFor().length);
        assertEquals(ResponseStatusException.class, transactional.noRollbackFor()[0]);
    }

    private EligibilityEvaluationResult evaluation(String status) {
        return new EligibilityEvaluationResult(
                42L, null, status, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(), List.of(), List.of(), List.of(),
                "Test eligibility result.", BigDecimal.valueOf(70), LocalDateTime.now());
    }

    private void setId(Object entity, Long id) throws Exception {
        Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(entity, id);
    }
}
