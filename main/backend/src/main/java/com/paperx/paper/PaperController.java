package com.paperx.paper;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class PaperController {
    private final PaperService paperService;

    public PaperController(PaperService paperService) {
        this.paperService = paperService;
    }

    @PostMapping("/knowledge-bases/{kbId}/papers")
    PaperUploadResponse upload(
            @PathVariable Long kbId,
            @RequestParam boolean copyrightConfirmed,
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return paperService.upload(kbId, copyrightConfirmed, file, authentication.getName());
    }

    @GetMapping("/knowledge-bases/{kbId}/papers")
    PaperListResponse list(
            @PathVariable Long kbId,
            @RequestParam(name = "tags", required = false) List<String> tags,
            Authentication authentication
    ) {
        return paperService.list(kbId, authentication.getName(), tags);
    }

    @GetMapping("/knowledge-bases/{kbId}/papers/tags")
    PaperTagCandidatesResponse listTagCandidates(
            @PathVariable Long kbId,
            Authentication authentication
    ) {
        return new PaperTagCandidatesResponse(paperService.listTagCandidates(kbId, authentication.getName()));
    }

    @PostMapping("/papers/batch-delete")
    Map<String, Object> batchDelete(@RequestBody Map<String, List<Long>> request, Authentication authentication) {
        return paperService.batchDelete(request.get("paperIds"), authentication.getName());
    }

    @PatchMapping("/papers/{paperId}/tags")
    PaperTagsResponse updateTags(
            @PathVariable Long paperId,
            @RequestBody PaperTagsUpdateRequest request,
            Authentication authentication
    ) {
        return paperService.updateTags(paperId, request, authentication.getName());
    }
}