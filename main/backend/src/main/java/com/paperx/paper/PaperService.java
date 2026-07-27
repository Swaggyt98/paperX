package com.paperx.paper;

import com.paperx.deletion.DeletionJob;
import com.paperx.deletion.DeletionService;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class PaperService {
    static final String PARSE_EXCHANGE = "paperx.paper.parse";
    static final String PARSE_ROUTING_KEY = "paper.parse.requested";
    private static final long MAX_FILE_SIZE = 200L * 1024L * 1024L;

    private final UserAccountRepository userAccountRepository;
    private final PaperRepository paperRepository;
    private final PaperObjectStorage paperObjectStorage;
    private final RabbitTemplate rabbitTemplate;
    private final DeletionService deletionService;

    public PaperService(
            UserAccountRepository userAccountRepository,
            PaperRepository paperRepository,
            PaperObjectStorage paperObjectStorage,
            RabbitTemplate rabbitTemplate,
            DeletionService deletionService
    ) {
        this.userAccountRepository = userAccountRepository;
        this.paperRepository = paperRepository;
        this.paperObjectStorage = paperObjectStorage;
        this.rabbitTemplate = rabbitTemplate;
        this.deletionService = deletionService;
    }

    public PaperUploadResponse upload(Long knowledgeBaseId, boolean copyrightConfirmed, MultipartFile file, String username) {
        if (!copyrightConfirmed) {
            throw new PaperCopyrightRequiredException();
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new PaperTooLargeException();
        }
        if (!isPdf(file)) {
            throw new PaperTypeInvalidException();
        }

        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        Long ownerId = paperRepository.findKnowledgeBaseOwnerId(knowledgeBaseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge base not found."));
        if (!ownerId.equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Knowledge base forbidden.");
        }

        String filename = file.getOriginalFilename() == null ? "paper.pdf" : file.getOriginalFilename();
        String objectKey = "knowledge-bases/" + knowledgeBaseId + "/papers/" + UUID.randomUUID() + "/" + filename;
        paperObjectStorage.store(objectKey, file);
        Long paperId = paperRepository.createPaper(
                knowledgeBaseId,
                user.id(),
                filename,
                objectKey,
                file.getContentType() == null ? "application/pdf" : file.getContentType(),
                file.getSize()
        );
        Long parseTaskId = paperRepository.createParseTask(paperId);
        rabbitTemplate.convertAndSend(
                PARSE_EXCHANGE,
                PARSE_ROUTING_KEY,
                new PaperParseMessage(paperId, parseTaskId, knowledgeBaseId, objectKey)
        );
        return new PaperUploadResponse(paperId, parseTaskId, "PROCESSING");
    }

    public PaperListResponse list(Long knowledgeBaseId, String username) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        Long ownerId = paperRepository.findKnowledgeBaseOwnerId(knowledgeBaseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge base not found."));
        if (!ownerId.equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Knowledge base forbidden.");
        }

        List<PaperResponse> papers = paperRepository.findByKnowledgeBaseId(knowledgeBaseId);
        return new PaperListResponse(papers, papers.size());
    }

    public PaperDetailResponse detail(Long paperId, String username) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        PaperResponse paper = paperRepository.findById(paperId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paper not found."));
        if (!paper.ownerId().equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Paper forbidden.");
        }
        return new PaperDetailResponse(paper, paperRepository.findParagraphsByPaperId(paperId));
    }
    public OpenPaperFile openFile(Long paperId, String username) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        PaperRepository.FileAccess file = paperRepository.findFileAccessById(paperId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paper not found."));
        if (!file.ownerId().equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Paper forbidden.");
        }
        return new OpenPaperFile(
                file.originalFilename(),
                file.contentType() == null ? "application/pdf" : file.contentType(),
                file.fileSize(),
                paperObjectStorage.open(file.objectKey())
        );
    }

    public record OpenPaperFile(
            String filename,
            String contentType,
            Long fileSize,
            java.io.InputStream stream
    ) {
    }


    public Map<String, Object> batchDelete(List<Long> paperIds, String username) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        List<Long> jobIds = new java.util.ArrayList<>();
        for (Long paperId : paperIds) {
            DeletionJob job = deletionService.deletePaper(username, paperId);
            jobIds.add(job.id());
        }
        return Map.of("deletionJobIds", jobIds, "deleted", jobIds.size());
    }

    private boolean isPdf(MultipartFile file) {
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        return filename.endsWith(".pdf") && "application/pdf".equals(contentType);
    }
}
