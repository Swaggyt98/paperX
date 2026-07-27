package com.paperx.paper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;

@RestController
@RequestMapping("/api/v1/papers/{paperId}")
public class PaperPageRenderController {

    private final PaperPageRenderer renderer;
    private final UserAccountRepository userAccountRepository;

    @Autowired
    public PaperPageRenderController(PaperPageRenderer renderer, UserAccountRepository userAccountRepository) {
        this.renderer = renderer;
        this.userAccountRepository = userAccountRepository;
    }

    @GetMapping(path = "/pages/{pageNo}/render", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> render(
            @PathVariable Long paperId,
            @PathVariable int pageNo,
            @RequestParam(defaultValue = "1200") int width,
            Authentication authentication) {
        UserAccount user = userAccountRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException(authentication.getName()));
        byte[] png = renderer.render(paperId, user.id(), pageNo, width);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }
}