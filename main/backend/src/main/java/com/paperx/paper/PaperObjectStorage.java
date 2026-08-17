package com.paperx.paper;

import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

public interface PaperObjectStorage {
    void store(String objectKey, MultipartFile file);

    InputStream open(String objectKey);

    InputStream openRange(String objectKey, long offset, long length);

    void remove(String objectKey);
}
