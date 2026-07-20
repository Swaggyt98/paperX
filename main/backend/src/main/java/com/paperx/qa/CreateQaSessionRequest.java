package com.paperx.qa;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateQaSessionRequest(
        @NotBlank @Size(max = 120) String title
) {
}
