package com.paperx.paper;

import java.util.List;
import java.util.Set;

public final class PdfLocationValidator {
    private static final Set<Integer> VALID_ROTATIONS = Set.of(0, 90, 180, 270);

    private PdfLocationValidator() {
    }

    public static void validate(PdfLocation location, Integer paragraphPageNo) {
        if (location == null) {
            return;
        }
        require(paragraphPageNo != null && paragraphPageNo >= 1
                && location.pageNo() != null && location.pageNo().equals(paragraphPageNo));
        require(finitePositive(location.pageWidth()) && finitePositive(location.pageHeight()));
        require(location.sourceRotation() != null && VALID_ROTATIONS.contains(location.sourceRotation()));
        require(location.lineRects() != null && !location.lineRects().isEmpty());
        for (List<Double> rect : location.lineRects()) {
            require(rect != null && rect.size() == 4 && rect.stream().allMatch(PdfLocationValidator::finite));
            double x0 = rect.get(0);
            double y0 = rect.get(1);
            double x1 = rect.get(2);
            double y1 = rect.get(3);
            require(x0 >= 0 && y0 >= 0 && x1 > x0 && y1 > y0);
            require(x1 <= location.pageWidth() && y1 <= location.pageHeight());
        }
    }

    private static boolean finitePositive(Double value) {
        return finite(value) && value > 0;
    }

    private static boolean finite(Double value) {
        return value != null && Double.isFinite(value);
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new IllegalArgumentException("PDF location is invalid.");
        }
    }
}
