package com.paperx.paper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Reacts to {@link PaperParsedEvent} by initialising the structured
 * reading card row in the PENDING state, then publishing a
 * {@code paperx.paper.card} RabbitMQ message that the AI
 * {@code card_generator} consumer picks up. The AI service then writes
 * the SUCCEEDED / FAILED card back via the internal callback endpoint.
 *
 * <p>Both methods participate in the parse-callback transaction
 * ({@code BEFORE_COMMIT} writes the PENDING row, {@code AFTER_COMMIT}
 * publishes the message); Spring manages the transactional
 * participation for {@code @TransactionalEventListener} so we do not
 * annotate the methods with {@code @Transactional}.
 */
@Component
public class CardOrchestrationService {
    private static final Logger logger = LoggerFactory.getLogger(CardOrchestrationService.class);

    private final PaperStructuredCardService cardService;
    private final PaperRepository paperRepository;
    private final CardGenerationPublisher cardGenerationPublisher;

    public CardOrchestrationService(
            PaperStructuredCardService cardService,
            PaperRepository paperRepository,
            CardGenerationPublisher cardGenerationPublisher
    ) {
        this.cardService = cardService;
        this.paperRepository = paperRepository;
        this.cardGenerationPublisher = cardGenerationPublisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void initCardRow(PaperParsedEvent event) {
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
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishCardGeneration(PaperParsedEvent event) {
        if (event.paperId() == null) {
            return;
        }
        var paperOpt = paperRepository.findById(event.paperId());
        if (paperOpt.isEmpty()) {
            logger.warn(
                    "card_publish_skipped paper_id={} reason=paper_not_found",
                    event.paperId()
            );
            return;
        }
        var paper = paperOpt.get();
        if (!"PARSED".equals(paper.status())) {
            logger.warn(
                    "card_publish_skipped paper_id={} reason=paper_status={}",
                    event.paperId(),
                    paper.status()
            );
            return;
        }
        try {
            cardGenerationPublisher.publishCardGeneration(
                    event.paperId(),
                    paper.knowledgeBaseId()
            );
        } catch (RuntimeException ex) {
            // The card row is already PENDING; the failure is logged and
            // a future re-trigger of PaperParsedEvent (or a manual
            // admin reissue) can drive it forward.
            logger.error(
                    "card publish failed paper_id={}",
                    event.paperId(),
                    ex
            );
        }
    }
}
