package com.paperx.paper;

import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

public interface PaperObjectStorage {
    void store(String objectKey, MultipartFile file);

    InputStream open(String objectKey);

    void remove(String objectKey);
}