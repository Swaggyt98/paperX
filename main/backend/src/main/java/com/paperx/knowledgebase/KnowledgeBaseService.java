package com.paperx.knowledgebase;

import com.paperx.deletion.DeletionJob;
import com.paperx.deletion.DeletionService;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class KnowledgeBaseService {
    private final UserAccountRepository userAccountRepository;
    private final KnowledgeBaseRepository knowledgeBaseRepository;
    private final DeletionService deletionService;

    public KnowledgeBaseService(
            UserAccountRepository userAccountRepository,
            KnowledgeBaseRepository knowledgeBaseRepository,
            DeletionService deletionService
    ) {
        this.userAccountRepository = userAccountRepository;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.deletionService = deletionService;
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

    public DeletionJob delete(String username, Long kbId) {
        UserAccount user = findUser(username);
        List<KnowledgeBaseResponse> owned = knowledgeBaseRepository.findByOwnerId(user.id());
        if (owned.stream().noneMatch(kb -> kb.id().equals(kbId))) {
            throw new KnowledgeBaseForbiddenException();
        }
        return deletionService.deleteKnowledgeBase(username, kbId);
    }

    private UserAccount findUser(String username) {
        return userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }
}
