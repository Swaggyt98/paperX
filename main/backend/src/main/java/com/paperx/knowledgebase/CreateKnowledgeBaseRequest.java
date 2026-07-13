package com.paperx.knowledgebase;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CreateKnowledgeBaseRequest(
        @NotBlank String name,
        @NotBlank String researchArea,
        String description,
        @NotNull List<String> tags,
        @NotBlank String visibility,
        @NotBlank String domain
) {
}
