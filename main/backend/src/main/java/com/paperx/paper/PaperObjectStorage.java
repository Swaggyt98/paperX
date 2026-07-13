package com.paperx.paper;

import org.springframework.web.multipart.MultipartFile;

public interface PaperObjectStorage {
    void store(String objectKey, MultipartFile file);
}
