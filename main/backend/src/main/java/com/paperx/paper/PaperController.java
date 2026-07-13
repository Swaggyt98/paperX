package com.paperx.paper;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/knowledge-bases/{kbId}/papers")
public class PaperController {
    private final PaperService paperService;

    public PaperController(PaperService paperService) {
        this.paperService = paperService;
    }

    @PostMapping
    PaperUploadResponse upload(
            @PathVariable Long kbId,
            @RequestParam boolean copyrightConfirmed,
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        return paperService.upload(kbId, copyrightConfirmed, file, authentication.getName());
    }

    @GetMapping
    PaperListResponse list(@PathVariable Long kbId, Authentication authentication) {
        return paperService.list(kbId, authentication.getName());
    }
}
