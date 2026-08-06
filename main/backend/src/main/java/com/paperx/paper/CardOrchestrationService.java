package com.paperx.paper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reacts to {@link PaperParsedEvent} by initialising the structured
 * reading card row in the PENDING state.
 *
 * <p>RabbitMQ dispatch to the AI {@code card_generator} is intentionally
 * deferred; the {@code TODO(ai-card-generator)} comment below marks the
 * exact insertion point so the next slice can wire the publisher without
 * re-reading the surrounding code. Until that slice ships the card
 * generator only kicks in once the AI service is integrated and the
 * internal callback is implemented end-to-end.
 */
@Component
public class CardOrchestrationService {
    private static final Logger logger = LoggerFactory.getLogger(CardOrchestrationService.class);

    private final PaperStructuredCardService cardService;

    public CardOrchestrationService(PaperStructuredCardService cardService) {
        this.cardService = cardService;
    }

    @Transactional
    @EventListener
    public void onPaperParsed(PaperParsedEvent event) {
        if (event.paperId() == null) {
            return;
        }
        try {
            cardService.initPending(event.paperId());
        } catch (RuntimeException ex) {
            // Card generation is best-effort; a failure here must not
            // bubble up to the parse callback transaction or to the AI
            // caller. The paper remains PARSED; users see a null card.
            logger.error(
                    "card pending init failed paper_id={}",
                    event.paperId(),
                    ex
            );
            return;
        }
        // TODO(ai-card-generator): enqueue paperx.card.generate via RabbitTemplate
        // once the AI card_generator slice lands. Keeping this listener
        // alive means future code only has to swap the no-op below for
        // the real publisher.
    }
}