package com.paperx.paper;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpByteRangeTest {
    @Test
    void parsesSupportedSingleRanges() {
        assertThat(HttpByteRange.parse("bytes=10-19", 100)).isEqualTo(new HttpByteRange(10, 19));
        assertThat(HttpByteRange.parse("bytes=90-", 100)).isEqualTo(new HttpByteRange(90, 99));
        assertThat(HttpByteRange.parse("bytes=-10", 100)).isEqualTo(new HttpByteRange(90, 99));
    }

    @Test
    void rejectsUnsatisfiableOrMalformedRanges() {
        assertThatThrownBy(() -> HttpByteRange.parse("bytes=100-110", 100))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
        assertThatThrownBy(() -> HttpByteRange.parse("bytes=0-1,4-5", 100))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
        assertThatThrownBy(() -> HttpByteRange.parse("bytes=-", 100))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
        assertThatThrownBy(() -> HttpByteRange.parse("bytes=-0", 100))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
        assertThatThrownBy(() -> HttpByteRange.parse("bytes=-1-2", 100))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
        assertThatThrownBy(() -> HttpByteRange.parse("bytes=20-10", 100))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
        assertThatThrownBy(() -> HttpByteRange.parse("items=0-1", 100))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
        assertThatThrownBy(() -> HttpByteRange.parse("bytes=0-1", 0))
                .isInstanceOf(PaperRangeNotSatisfiableException.class);
    }
}
