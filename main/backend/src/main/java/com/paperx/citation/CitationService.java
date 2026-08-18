package com.paperx.citation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paperx.paper.PdfLocation;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CitationService {
    private final CitationRepository repository;
    private final UserAccountRepository userAccountRepository;
    private final ObjectMapper objectMapper;

    public CitationService(
            CitationRepository repository,
            UserAccountRepository userAccountRepository,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.userAccountRepository = userAccountRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public CitationResponse get(String username, Long citationId) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        CitationAccess citation = repository.find(citationId).orElseThrow(CitationNotFoundException::new);
        if (!citation.userId().equals(user.id())
                || !citation.knowledgeBaseOwnerId().equals(user.id())
                || !citation.paperOwnerId().equals(user.id())) {
            throw new CitationNotFoundException();
        }
        return new CitationResponse(citation.citationId(), citation.quoteText(), citation.paperId(),
                citation.paperTitle(), citation.paragraphId(), citation.pageNo(), parseLocation(citation.locationJson()),
                citation.kind(), citation.targetNo(), citation.caption());
    }

    /**
     * Persist a citation row. Validates that {@code target_no} points at an
     * existing row in the matching Docling-extracted carrying table when
     * {@code kind != PARAGRAPH}. Returns the freshly inserted citation id
     * wrapped with its post-write metadata so callers can echo the row back
     * without a separate SELECT.
     */
    @Transactional
    public CitationResponse createCitation(
            long paperId,
            long qaMessageId,
            Long paragraphId,
            CitationKind kind,
            Integer targetNo,
            String caption,
            Integer pageNo,
            String locationJson,
            String snippet
    ) {
        CitationKind safeKind = kind == null ? CitationKind.DEFAULT : kind;
        Long safeParagraphId = paragraphId;
        Integer safeTargetNo = targetNo;
        if (safeKind == CitationKind.PARAGRAPH) {
            if (safeParagraphId == null || safeParagraphId <= 0) {
                throw new CitationNotFoundException();
            }
            safeTargetNo = null;
        } else {
            if (safeTargetNo == null) {
                throw new CitationNotFoundException();
            }
            safeParagraphId = null;
            int exists = repository.countTargetsForKind(paperId, safeKind, safeTargetNo);
            if (exists == 0) {
                throw new CitationNotFoundException();
            }
        }

        String label = "C-" + System.nanoTime();
        Long newId = repository.insert(new CitationRepository.CitationRow(
                qaMessageId,
                paperId,
                safeParagraphId,
                pageNo == null ? 0 : pageNo,
                snippet == null ? "" : snippet,
                locationJson,
                "",
                label,
                safeKind,
                safeTargetNo,
                caption
        ));
        return new CitationResponse(newId, snippet == null ? "" : snippet,
                paperId, "", safeParagraphId, pageNo == null ? 0 : pageNo,
                parseLocation(locationJson), safeKind, safeTargetNo, caption);
    }

    private PdfLocation parseLocation(String locationJson) {
        if (locationJson == null) {
            return null;
        }
        try {
            return objectMapper.readValue(locationJson, PdfLocation.class);
        } catch (Exception exception) {
            throw new IllegalStateException("Stored citation location is invalid.", exception);
        }
    }
}
