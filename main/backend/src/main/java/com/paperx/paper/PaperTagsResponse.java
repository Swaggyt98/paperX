package com.paperx.paper;

import java.util.List;

/**
 * Response for {@code PATCH /api/v1/papers/{paperId}/tags} and the tag
 * candidate lookup. {@code paper} returns the refreshed paper so the
 * front-end can synchronise its in-memory state; {@code candidates} is the
 * sorted list of distinct tags currently used within the same knowledge
 * base, useful for suggesting auto-completions while editing.
 */
public record PaperTagsResponse(PaperResponse paper, List<String> candidates) {
}