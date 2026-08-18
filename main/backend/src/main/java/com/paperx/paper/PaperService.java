package com.paperx.paper;

import com.paperx.deletion.DeletionJob;
import com.paperx.deletion.DeletionService;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class PaperService {
    static final String PARSE_EXCHANGE = "paperx.paper.parse";
    static final String PARSE_ROUTING_KEY = "paper.parse.requested";
    private static final long MAX_FILE_SIZE = 200L * 1024L * 1024L;
    private static final int SHA256_BUFFER_BYTES = 16 * 1024;
    private static final int MAX_TAG_LENGTH = 40;
    private static final int MAX_TAGS_PER_PAPER = 24;

    private final UserAccountRepository userAccountRepository;
    private final PaperRepository paperRepository;
    private final PaperObjectStorage paperObjectStorage;
    private final RabbitTemplate rabbitTemplate;
    private final DeletionService deletionService;
    private final PaperStructuredCardService paperStructuredCardService;

    public PaperService(
            UserAccountRepository userAccountRepository,
            PaperRepository paperRepository,
            PaperObjectStorage paperObjectStorage,
            RabbitTemplate rabbitTemplate,
            DeletionService deletionService,
            PaperStructuredCardService paperStructuredCardService
    ) {
        this.userAccountRepository = userAccountRepository;
        this.paperRepository = paperRepository;
        this.paperObjectStorage = paperObjectStorage;
        this.rabbitTemplate = rabbitTemplate;
        this.deletionService = deletionService;
        this.paperStructuredCardService = paperStructuredCardService;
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
        if (!user.whitelistEnabled() && !user.roles().contains("ROOT")) {
            throw new PaperPermissionDeniedException();
        }
        Long ownerId = paperRepository.findKnowledgeBaseOwnerId(knowledgeBaseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge base not found."));
        if (!ownerId.equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Knowledge base forbidden.");
        }

        String fileHash = computeSha256(file);
        Optional<PaperResponse> existing = paperRepository.findByKnowledgeBaseIdAndFileHash(knowledgeBaseId, fileHash);
        if (existing.isPresent()) {
            throw duplicateFor(existing.get());
        }

        String filename = file.getOriginalFilename() == null ? "paper.pdf" : file.getOriginalFilename();
        String objectKey = "knowledge-bases/" + knowledgeBaseId + "/papers/" + UUID.randomUUID() + "/" + filename;
        paperObjectStorage.store(objectKey, file);

        Long paperId;
        try {
            paperId = paperRepository.createPaper(
                    knowledgeBaseId,
                    user.id(),
                    filename,
                    objectKey,
                    file.getContentType() == null ? "application/pdf" : file.getContentType(),
                    file.getSize(),
                    fileHash
            );
        } catch (DuplicateKeyException raceLost) {
            Optional<PaperResponse> winner = paperRepository.findByKnowledgeBaseIdAndFileHash(knowledgeBaseId, fileHash);
            bestEffortDelete(objectKey);
            throw duplicateFor(winner.orElseThrow(() -> new PaperDuplicateException(0L, 0L, "PROCESSING")));
        }
        Long parseTaskId = paperRepository.createParseTask(paperId);
        rabbitTemplate.convertAndSend(
                PARSE_EXCHANGE,
                PARSE_ROUTING_KEY,
                new PaperParseMessage(paperId, parseTaskId, knowledgeBaseId, objectKey)
        );
        return new PaperUploadResponse(paperId, parseTaskId, "PROCESSING");
    }

    private PaperDuplicateException duplicateFor(PaperResponse existing) {
        Long parseTaskId = paperRepository.findLatestParseTaskIdByPaperId(existing.id()).orElse(0L);
        return new PaperDuplicateException(existing.id(), parseTaskId, existing.status());
    }

    private void bestEffortDelete(String objectKey) {
        try {
            paperObjectStorage.remove(objectKey);
        } catch (RuntimeException ignored) {
            // Cleanup is best-effort; idempotent clean-up runs on the deletion pipeline if the object lingers.
        }
    }

    static String computeSha256(MultipartFile file) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable in this JRE.", ex);
        }
        try (InputStream stream = file.getInputStream()) {
            byte[] buffer = new byte[SHA256_BUFFER_BYTES];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read upload stream for hashing.", ex);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    public PaperListResponse list(Long knowledgeBaseId, String username, List<String> tagFilters) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        Long ownerId = paperRepository.findKnowledgeBaseOwnerId(knowledgeBaseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge base not found."));
        if (!ownerId.equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Knowledge base forbidden.");
        }

        List<String> sanitisedFilters = sanitiseTagFilters(tagFilters);
        List<PaperResponse> papers = paperRepository.findByKnowledgeBaseId(knowledgeBaseId, sanitisedFilters);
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
        PaperStructuredCardResponse card = paperStructuredCardService.getByPaperId(paperId)
                .map(PaperStructuredCardResponse::from)
                .orElse(null);
        return new PaperDetailResponse(paper, paperRepository.findParagraphsByPaperId(paperId), card);
    }

    public PaperTagsResponse updateTags(Long paperId, PaperTagsUpdateRequest request, String username) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        PaperResponse existing = paperRepository.findById(paperId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paper not found."));
        if (!existing.ownerId().equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Paper forbidden.");
        }
        List<String> normalised = normaliseTags(request == null ? null : request.tags());
        paperRepository.updateTags(paperId, normalised);
        PaperResponse refreshed = paperRepository.findById(paperId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paper not found."));
        List<String> candidates = paperRepository.findTagsByKnowledgeBaseId(refreshed.knowledgeBaseId());
        return new PaperTagsResponse(refreshed, candidates);
    }

    public List<String> listTagCandidates(Long knowledgeBaseId, String username) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        Long ownerId = paperRepository.findKnowledgeBaseOwnerId(knowledgeBaseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge base not found."));
        if (!ownerId.equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Knowledge base forbidden.");
        }
        return paperRepository.findTagsByKnowledgeBaseId(knowledgeBaseId);
    }

    static List<String> normaliseTags(List<String> raw) {
        if (raw == null) {
            throw new PaperTagsUpdateException("tags payload is required");
        }
        if (raw.size() > MAX_TAGS_PER_PAPER) {
            throw new PaperTagsUpdateException("Tags cannot exceed " + MAX_TAGS_PER_PAPER + " entries per paper.");
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String value : raw) {
            if (value == null) {
                throw new PaperTagsUpdateException("Tags must not contain null entries.");
            }
            String trimmed = value.trim();
            if (trimmed.isEmpty()) {
                throw new PaperTagsUpdateException("Tags must not be empty.");
            }
            if (trimmed.length() > MAX_TAG_LENGTH) {
                throw new PaperTagsUpdateException("Tag \"" + trimmed + "\" exceeds " + MAX_TAG_LENGTH + " characters.");
            }
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (!seen.add(lower)) {
                throw new PaperTagsUpdateException("Duplicate tag: " + trimmed);
            }
        }
        List<String> ordered = new ArrayList<>(seen);
        ordered.sort(Comparator.naturalOrder());
        return ordered;
    }

    static List<String> sanitiseTagFilters(List<String> filters) {
        if (filters == null || filters.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String filter : filters) {
            if (filter == null) {
                continue;
            }
            String trimmed = filter.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            seen.add(trimmed.toLowerCase(Locale.ROOT));
        }
        return new ArrayList<>(seen);
    }

    public OpenPaperFile openFile(Long paperId, String username, String rangeHeader) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        PaperRepository.FileAccess file = paperRepository.findFileAccessById(paperId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paper not found."));
        if (!file.ownerId().equals(user.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Paper forbidden.");
        }
        HttpByteRange range = rangeHeader == null ? null : HttpByteRange.parse(rangeHeader, file.fileSize());
        return new OpenPaperFile(
                file.originalFilename(),
                file.contentType() == null ? "application/pdf" : file.contentType(),
                file.fileSize(),
                range == null ? paperObjectStorage.open(file.objectKey())
                        : paperObjectStorage.openRange(file.objectKey(), range.start(), range.length()),
                range
        );
    }
    public record OpenPaperFile(
            String filename,
            String contentType,
            long fileSize,
            java.io.InputStream stream,
            HttpByteRange range
    ) {
        public long responseLength() {
            return range == null ? fileSize : range.length();
        }
    }

    public Map<String, Object> batchDelete(List<Long> paperIds, String username) {
        List<Long> jobIds = deletionService.deletePapers(username, paperIds).stream()
                .map(DeletionJob::id)
                .toList();
        return Map.of("deletionJobIds", jobIds, "deleted", jobIds.size());
    }

    private boolean isPdf(MultipartFile file) {
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        return filename.endsWith(".pdf") && "application/pdf".equals(contentType);
    }
    /**
     * Docling parse-callback entry point. Persists figures / tables / formulas,
     * stamps the parser on existing paragraphs, and updates file_etag so
     * identical inputs short-circuit future callbacks.
     *
     * <p>If the incoming fileEtag matches the previously persisted etag,
     * we treat the call as idempotent and skip re-persisting the artefacts,
     * but still mark the task SUCCEEDED so the worker does not retry.
     */
    @Transactional
    public void handleParseSuccess(long parseTaskId,
                                    PaperParseCallbackDtos.PaperParseResultDto dto) {
        Long paperId = paperRepository.findPaperIdByTaskId(parseTaskId);
        Optional<String> existingEtag = paperRepository.findFileEtag(paperId);
        if (dto.fileEtag() != null && existingEtag.isPresent()
                && dto.fileEtag().equals(existingEtag.get())) {
            paperRepository.markParseTaskSucceeded(parseTaskId);
            return;
        }
        paperRepository.replaceParsedArtifacts(paperId, dto);
        if (dto.fileEtag() != null) {
            paperRepository.updateFileEtag(paperId, dto.fileEtag());
        }
        paperRepository.markParseTaskSucceeded(parseTaskId);
    }
}
