package com.paperx.citation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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
            throw new CitationForbiddenException();
        }
        return new CitationResponse(citation.citationId(), citation.paragraphText(), citation.paperId(),
                citation.paperTitle(), citation.paragraphId(), citation.pageNo(), parseBbox(citation.bboxJson()));
    }

    private List<Double> parseBbox(String bboxJson) {
        if (bboxJson == null) {
            return null;
        }
        try {
            return objectMapper.readValue(bboxJson, new TypeReference<>() { });
        } catch (Exception exception) {
            throw new IllegalStateException("Stored citation bbox is invalid.", exception);
        }
    }
}
