package com.paperx.paper;

import java.util.List;

/**
 * Body of {@code PATCH /api/v1/papers/{paperId}/tags}.
 *
 * <p>{@code tags} is the full set of tags to associate with the paper; the
 * field is always required (an empty list clears the paper's tags). Each
 * non-empty tag is trimmed by the controller, then validated for length and
 * uniqueness. Duplicates or blank tags are rejected with
 * {@link PaperTagsUpdateException} (HTTP 400 / {@code PAPER_TAGS_INVALID}).
 */
public record PaperTagsUpdateRequest(List<String> tags) {
}