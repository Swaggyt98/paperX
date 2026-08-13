package com.paperx.paper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record HttpByteRange(long start, long end) {
    private static final Pattern SINGLE_RANGE = Pattern.compile("^bytes=(\\d*)-(\\d*)$");

    public long length() {
        return end - start + 1;
    }

    public static HttpByteRange parse(String header, long size) {
        if (size <= 0 || header == null || header.contains(",")) {
            throw new PaperRangeNotSatisfiableException(size);
        }
        Matcher matcher = SINGLE_RANGE.matcher(header.trim());
        if (!matcher.matches() || (matcher.group(1).isEmpty() && matcher.group(2).isEmpty())) {
            throw new PaperRangeNotSatisfiableException(size);
        }
        try {
            if (matcher.group(1).isEmpty()) {
                long suffixLength = Long.parseLong(matcher.group(2));
                if (suffixLength <= 0) {
                    throw new PaperRangeNotSatisfiableException(size);
                }
                return new HttpByteRange(Math.max(0, size - suffixLength), size - 1);
            }
            long start = Long.parseLong(matcher.group(1));
            long requestedEnd = matcher.group(2).isEmpty() ? size - 1 : Long.parseLong(matcher.group(2));
            if (start >= size || requestedEnd < start) {
                throw new PaperRangeNotSatisfiableException(size);
            }
            return new HttpByteRange(start, Math.min(requestedEnd, size - 1));
        } catch (NumberFormatException exception) {
            throw new PaperRangeNotSatisfiableException(size);
        }
    }
}
