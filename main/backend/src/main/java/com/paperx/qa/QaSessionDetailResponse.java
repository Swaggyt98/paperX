package com.paperx.qa;

import java.util.List;

public record QaSessionDetailResponse(
        QaSessionResponse session,
        List<QaMessageHistoryResponse> messages
) {
}
