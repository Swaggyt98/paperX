package com.paperx.qa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

@Component
public class AiAgentClient {
    private static final String PATH = "/api/v1/agent/answer";
    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public AiAgentClient(
            @Value("${paperx.ai-service.base-url}") String baseUrl,
            @Value("${paperx.internal-token}") String internalToken,
            @Value("${paperx.ai-service.timeout:190s}") Duration timeout
    ) {
        this(configuredBuilder(timeout), baseUrl, internalToken);
    }

    public AiAgentClient(
            RestClient.Builder builder,
            @Value("${paperx.ai-service.base-url}") String baseUrl,
            @Value("${paperx.internal-token}") String internalToken
    ) {
        this.restClient = builder
                .baseUrl(baseUrl)
                .defaultHeader("X-PaperX-Internal-Token", internalToken)
                .build();
    }

    public AiAgentResponse answer(AiAgentRequest request) {
        try {
            AiAgentResponse response = restClient.post()
                    .uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(AiAgentResponse.class);
            if (response == null) {
                throw new QaResponseInvalidException();
            }
            return response;
        } catch (HttpStatusCodeException exception) {
            if (isInvalidResponse(exception.getResponseBodyAsString())) {
                throw new QaResponseInvalidException();
            }
            throw new QaModelFailedException();
        } catch (ResourceAccessException exception) {
            throw new QaModelFailedException();
        } catch (QaResponseInvalidException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new QaResponseInvalidException();
        }
    }

    private boolean isInvalidResponse(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            return "QA_RESPONSE_INVALID".equals(root.path("detail").path("code").asText());
        } catch (Exception ignored) {
            return false;
        }
    }

    private static RestClient.Builder configuredBuilder(Duration timeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        return RestClient.builder().requestFactory(requestFactory);
    }
}
