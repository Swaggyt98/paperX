package com.paperx.qa;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class QaAnswerServiceLoggingTest {
    private static final QaSessionAccess SESSION = new QaSessionAccess(22L, 3020L, 1001L);
    private static final SubmitQuestionRequest REQUEST = new SubmitQuestionRequest(
            "sensitive question", QaAnswerMode.CONCISE);

    @Test
    void logsResponseValidationStageWithoutSensitiveContent(CapturedOutput output) {
        QaSessionService sessions = mock(QaSessionService.class);
        QaRepository repository = mock(QaRepository.class);
        AiAgentClient client = mock(AiAgentClient.class);
        when(sessions.requireOwned("demo", 22L)).thenReturn(SESSION);
        when(repository.insertUserMessage(22L, REQUEST.question())).thenReturn(189L);
        when(client.answer(any())).thenReturn(null);

        QaAnswerService service = new QaAnswerService(sessions, repository, client);

        assertThatThrownBy(() -> service.answer("demo", 22L, REQUEST))
                .isInstanceOf(QaResponseInvalidException.class);

        assertThat(output).contains(
                "qa_backend_failed session_id=22 knowledge_base_id=3020 "
                        + "stage=response_validation code=QA_RESPONSE_INVALID "
                        + "error_type=QaResponseInvalidException");
        assertThat(output).doesNotContain("sensitive question");
    }

    @Test
    void logsPersistenceStageForDatabaseFailure(CapturedOutput output) {
        QaSessionService sessions = mock(QaSessionService.class);
        QaRepository repository = mock(QaRepository.class);
        AiAgentClient client = mock(AiAgentClient.class);
        when(sessions.requireOwned("demo", 22L)).thenReturn(SESSION);
        when(repository.insertUserMessage(22L, REQUEST.question())).thenReturn(189L);
        when(client.answer(any())).thenReturn(refused());
        when(repository.saveRefusal(any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("sensitive database detail"));

        QaAnswerService service = new QaAnswerService(sessions, repository, client);

        assertThatThrownBy(() -> service.answer("demo", 22L, REQUEST))
                .isInstanceOf(QaResponseInvalidException.class);

        assertThat(output).contains(
                "qa_backend_failed session_id=22 knowledge_base_id=3020 "
                        + "stage=persistence code=QA_RESPONSE_INVALID "
                        + "error_type=DataIntegrityViolationException");
        assertThat(output).doesNotContain("sensitive database detail");
    }

    private AiAgentResponse refused() {
        return new AiAgentResponse(
                "REFUSED", "No direct evidence.", List.of(), null, List.of(),
                "Unsupported.", "QA_EVIDENCE_NOT_FOUND", List.of("Direct evidence"),
                List.of("Add papers"),
                new AiAgentResponse.Retrieval(List.of(), List.of(), 8, false));
    }
}
