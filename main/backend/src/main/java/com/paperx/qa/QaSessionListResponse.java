package com.paperx.qa;

import java.util.List;

public record QaSessionListResponse(List<QaSessionResponse> list, long total) {
}
