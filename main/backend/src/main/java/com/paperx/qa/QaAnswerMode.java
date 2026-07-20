package com.paperx.qa;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Arrays;

public enum QaAnswerMode {
    CONCISE("concise"),
    DETAILED("detailed"),
    ACADEMIC("academic"),
    TABLE_COMPARE("table_compare"),
    REVIEW("review"),
    EXPERIMENT_DESIGN("experiment_design"),
    EVIDENCE_ONLY("evidence_only");

    private final String value;

    QaAnswerMode(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    @JsonCreator
    public static QaAnswerMode fromValue(String value) {
        return Arrays.stream(values())
                .filter(mode -> mode.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown QA answer mode."));
    }
}
