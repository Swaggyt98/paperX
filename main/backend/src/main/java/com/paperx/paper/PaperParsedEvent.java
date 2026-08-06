package com.paperx.paper;

/**
 * Spring application event published by
 * {@link PaperParseCallbackService} after a paper transitions to the
 * PARSED state. Listeners (currently
 * {@link CardOrchestrationService}) react to enqueue follow-up work such
 * as card generation.
 *
 * <p>The event only carries the paper id; listeners fetch any additional
 * state they need from the repository. This keeps the event small and
 * serialisation-friendly for future async dispatch.
 */
public record PaperParsedEvent(Long paperId) {
}