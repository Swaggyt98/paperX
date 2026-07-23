package com.paperx.knowledgebase;

import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class KnowledgeBaseService {
    private final UserAccountRepository userAccountRepository;
    private final KnowledgeBaseRepository knowledgeBaseRepository;

    public KnowledgeBaseService(
            UserAccountRepository userAccountRepository,
            KnowledgeBaseRepository knowledgeBaseRepository
    ) {
        this.userAccountRepository = userAccountRepository;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
    }

    public KnowledgeBaseCreateResponse create(String username, CreateKnowledgeBaseRequest request) {
        UserAccount user = findUser(username);
        return new KnowledgeBaseCreateResponse(knowledgeBaseRepository.create(user.id(), request));
    }

    public KnowledgeBaseListResponse list(String username) {
        UserAccount user = findUser(username);
        List<KnowledgeBaseResponse> knowledgeBases = knowledgeBaseRepository.findByOwnerId(user.id());
        return new KnowledgeBaseListResponse(knowledgeBases, knowledgeBases.size());
    }

    public void delete(String username, Long kbId) {
        UserAccount user = findUser(username);
        boolean deleted = knowledgeBaseRepository.deleteByIdAndOwner(kbId, user.id());
        if (!deleted) {
            throw new KnowledgeBaseForbiddenException();
        }
    }

    private UserAccount findUser(String username) {
        return userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }
}
