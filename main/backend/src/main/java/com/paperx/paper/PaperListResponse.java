package com.paperx.paper;

import java.util.List;

public record PaperListResponse(List<PaperResponse> list, int total) {
}
