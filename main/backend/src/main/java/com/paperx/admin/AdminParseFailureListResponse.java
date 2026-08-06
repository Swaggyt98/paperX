package com.paperx.admin;

import java.util.List;

public record AdminParseFailureListResponse(List<AdminParseFailureResponse> list, int total) {
}
