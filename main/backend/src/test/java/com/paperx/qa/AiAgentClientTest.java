package com.paperx.qa;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiAgentClientTest {
    @Test
    void sendsExactRequestAndDecodesAnsweredResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AiAgentClient client = new AiAgentClient(builder, "http://localhost:8000", "test-internal-token");
        server.expect(once(), requestTo("http://localhost:8000/api/v1/agent/answer"))
                .andExpect(header("X-PaperX-Internal-Token", "test-internal-token"))
                .andExpect(jsonPath("$.sessionId").value(6101))
                .andExpect(jsonPath("$.knowledgeBaseId").value(3001))
                .andExpect(jsonPath("$.question").value("What dataset?"))
                .andExpect(jsonPath("$.answerMode").value("table_compare"))
                .andRespond(withSuccess(answeredJson(), MediaType.APPLICATION_JSON));

        AiAgentResponse response = client.answer(new AiAgentRequest(
                6101L, 3001L, "What dataset?", QaAnswerMode.TABLE_COMPARE));

        assertThat(response.status()).isEqualTo("ANSWERED");
        assertThat(response.citations()).singleElement().satisfies(citation -> {
            assertThat(citation.chunkId()).isEqualTo("paper-4001-v1-chunk-0");
            assertThat(citation.paragraphId()).isEqualTo(7001L);
        });
        assertThat(response.retrieval().topK()).isEqualTo(8);
        assertThat(response.retrieval().fallbackUsed()).isFalse();
        assertThat(response.retrieval().hits()).containsExactly(
                new AiAgentResponse.RetrievalHit("paper-4001-v1-chunk-0", 4001L, List.of(7001L, 7002L)));
        assertThat(response.reviewBuckets()).containsExactly(
                new AiAgentResponse.ReviewBucket("method", "contrastive route",
                        "Grouped by cited method evidence.", List.of("paper-4001-v1-chunk-0"), List.of(4001L)));
        server.verify();
    }

    @Test
    void decodesRefusalResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AiAgentClient client = new AiAgentClient(builder, "http://localhost:8000", "test-internal-token");
        server.expect(requestTo("http://localhost:8000/api/v1/agent/answer"))
                .andRespond(withSuccess(refusedJson(), MediaType.APPLICATION_JSON));

        AiAgentResponse response = client.answer(new AiAgentRequest(
                6101L, 3001L, "Missing?", QaAnswerMode.CONCISE));

        assertThat(response.isRefused()).isTrue();
        assertThat(response.errorCode()).isEqualTo("QA_EVIDENCE_NOT_FOUND");
        assertThat(response.missingEvidence()).containsExactly("Direct experiment evidence");
    }

    @Test
    void mapsInvalidAgentOutputSeparatelyFromModelFailure() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AiAgentClient client = new AiAgentClient(builder, "http://localhost:8000", "test-internal-token");
        server.expect(requestTo("http://localhost:8000/api/v1/agent/answer"))
                .andRespond(withServerError().contentType(MediaType.APPLICATION_JSON).body(
                        "{\"detail\":{\"code\":\"QA_RESPONSE_INVALID\",\"message\":\"secret upstream detail\"}}"));

        assertThatThrownBy(() -> client.answer(new AiAgentRequest(
                6101L, 3001L, "Question", QaAnswerMode.CONCISE)))
                .isInstanceOf(QaResponseInvalidException.class)
                .hasMessageNotContaining("secret upstream detail");
    }

    @Test
    void mapsConnectionFailureWithoutLeakingCauseMessage() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AiAgentClient client = new AiAgentClient(builder, "http://localhost:8000", "test-internal-token");
        server.expect(requestTo("http://localhost:8000/api/v1/agent/answer"))
                .andRespond(withException(new java.net.SocketTimeoutException("secret endpoint")));

        assertThatThrownBy(() -> client.answer(new AiAgentRequest(
                6101L, 3001L, "Question", QaAnswerMode.CONCISE)))
                .isInstanceOf(QaModelFailedException.class)
                .hasMessageNotContaining("secret endpoint");
    }

    private String answeredJson() {
        return """
                {"status":"ANSWERED","answer":"## Conclusion\\nDataset A [C1]","citations":[
                  {"label":"C1","chunkId":"paper-4001-v1-chunk-0","paperId":4001,
                   "paragraphId":7001,"pageNo":3,"quoteText":"untrusted","supportClaim":"Dataset A"}],
                 "evidenceLevel":"HIGH","retrievedPapers":[{"paperId":4001,"score":0.82}],
                 "uncertainty":"Limited evidence.","errorCode":null,"missingEvidence":[],
                 "suggestedPaperDirections":[],"reviewBuckets":[{"bucketType":"method","label":"contrastive route",
                 "summary":"Grouped by cited method evidence.","chunkIds":["paper-4001-v1-chunk-0"],"paperIds":[4001]}],
                 "retrieval":{"chunkIds":["paper-4001-v1-chunk-0"],
                 "hits":[{"chunkId":"paper-4001-v1-chunk-0","paperId":4001,"paragraphIds":[7001,7002]}],
                 "topK":8,"fallbackUsed":false}}
                """;
    }

    private String refusedJson() {
        return """
                {"status":"REFUSED","answer":"No direct evidence.","citations":[],"evidenceLevel":null,
                 "retrievedPapers":[],"uncertainty":"Unsupported.","errorCode":"QA_EVIDENCE_NOT_FOUND",
                 "missingEvidence":["Direct experiment evidence"],"suggestedPaperDirections":["Add papers"],
                 "retrieval":{"chunkIds":[],"hits":[],"topK":8,"fallbackUsed":false}}
                """;
    }
}
