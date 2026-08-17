package com.paperx.paper;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/papers")
public class PaperDetailController {
    private final PaperService paperService;

    public PaperDetailController(PaperService paperService) {
        this.paperService = paperService;
    }

    @GetMapping("/{paperId}")
    PaperDetailResponse detail(@PathVariable Long paperId, Authentication authentication) {
        return paperService.detail(paperId, authentication.getName());
    }

    @GetMapping("/{paperId}/file")
    ResponseEntity<InputStreamResource> file(
            @PathVariable Long paperId,
            Authentication authentication,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String range
    ) {
        PaperService.OpenPaperFile file = paperService.openFile(paperId, authentication.getName(), range);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(file.filename(), StandardCharsets.UTF_8)
                .build());
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        headers.setContentLength(file.responseLength());
        if (file.range() != null) {
            headers.set(HttpHeaders.CONTENT_RANGE,
                    "bytes %d-%d/%d".formatted(file.range().start(), file.range().end(), file.fileSize()));
        }
        return new ResponseEntity<>(
                new InputStreamResource(file.stream()),
                headers,
                file.range() == null ? HttpStatus.OK : HttpStatus.PARTIAL_CONTENT
        );
    }
}
