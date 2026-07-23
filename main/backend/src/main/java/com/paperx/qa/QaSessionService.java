package com.paperx.qa;

import com.paperx.knowledgebase.KnowledgeBaseForbiddenException;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class QaSessionService {
    private final UserAccountRepository userAccountRepository;
    private final QaRepository repository;

    public QaSessionService(UserAccountRepository userAccountRepository, QaRepository repository) {
        this.userAccountRepository = userAccountRepository;
        this.repository = repository;
    }

    @Transactional
    public Long create(String username, Long knowledgeBaseId, CreateQaSessionRequest request) {
        UserAccount user = findUser(username);
        requireKnowledgeBaseOwner(user.id(), knowledgeBaseId);
        return repository.createSession(knowledgeBaseId, user.id(), request.title());
    }

    @Transactional(readOnly = true)
    public QaSessionListResponse list(String username, Long knowledgeBaseId) {
        UserAccount user = findUser(username);
        requireKnowledgeBaseOwner(user.id(), knowledgeBaseId);
        List<QaSessionResponse> sessions = repository.findSessions(knowledgeBaseId, user.id());
        return new QaSessionListResponse(sessions, sessions.size());
    }

    @Transactional(readOnly = true)
    public QaSessionDetailResponse get(String username, Long sessionId) {
        requireOwned(username, sessionId);
        QaSessionResponse session = repository.findSession(sessionId)
                .orElseThrow(QaSessionNotFoundException::new);
        return new QaSessionDetailResponse(session, repository.findMessages(sessionId));
    }

    @Transactional
    public void deleteSession(String username, Long sessionId) {
        requireOwned(username, sessionId);
        boolean deleted = repository.deleteSession(sessionId);
        if (!deleted) {
            throw new QaSessionNotFoundException();
        }
    }

    @Transactional
    public void deleteMessage(String username, Long messageId) {
        Long ownerUserId = repository.findMessageSessionUserId(messageId)
                .orElseThrow(QaSessionNotFoundException::new);
        UserAccount user = findUser(username);
        if (!ownerUserId.equals(user.id())) {
            throw new QaAccessDeniedException();
        }
        boolean deleted = repository.deleteMessage(messageId);
        if (!deleted) {
            throw new QaSessionNotFoundException();
        }
    }

    @Transactional(readOnly = true)
    public QaSessionAccess requireOwned(String username, Long sessionId) {
        UserAccount user = findUser(username);
        QaSessionAccess session = repository.findSessionAccess(sessionId)
                .orElseThrow(QaSessionNotFoundException::new);
        Long currentKnowledgeBaseOwner = repository.findKnowledgeBaseOwnerId(session.knowledgeBaseId())
                .orElseThrow(QaSessionNotFoundException::new);
        if (!session.userId().equals(user.id()) || !currentKnowledgeBaseOwner.equals(user.id())) {
            throw new QaAccessDeniedException();
        }
        return session;
    }

    private UserAccount findUser(String username) {
        return userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }

    private void requireKnowledgeBaseOwner(Long userId, Long knowledgeBaseId) {
        Long ownerId = repository.findKnowledgeBaseOwnerId(knowledgeBaseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge base not found."));
        if (!ownerId.equals(userId)) {
            throw new KnowledgeBaseForbiddenException();
        }
    }
}
