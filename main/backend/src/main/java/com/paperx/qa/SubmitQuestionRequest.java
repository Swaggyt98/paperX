package com.paperx.qa;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SubmitQuestionRequest(
        @NotBlank @Size(max = 4000) String question,
        @NotNull QaAnswerMode answerMode
) {
}
