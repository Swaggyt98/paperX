package com.paperx.deletion;

import java.io.Serializable;

public record PaperDeleteTaskMessage(
        Long paperId,
        Long jobId
) implements Serializable {
}
