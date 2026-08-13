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
        require(location.pageBox() != null && location.pageBox().size() == 4
                && location.pageBox().stream().allMatch(PdfLocationValidator::finite));
        double pageX0 = location.pageBox().get(0);
        double pageY0 = location.pageBox().get(1);
        double pageX1 = location.pageBox().get(2);
        double pageY1 = location.pageBox().get(3);
        require(pageX1 > pageX0 && pageY1 > pageY0);
        require(finitePositive(location.pageWidth()) && finitePositive(location.pageHeight()));
        require(sameDimension(location.pageWidth(), pageX1 - pageX0)
                && sameDimension(location.pageHeight(), pageY1 - pageY0));
        require(location.sourceRotation() != null && VALID_ROTATIONS.contains(location.sourceRotation()));
        require(location.lineRects() != null && !location.lineRects().isEmpty());
        for (List<Double> rect : location.lineRects()) {
            require(rect != null && rect.size() == 4 && rect.stream().allMatch(PdfLocationValidator::finite));
            double x0 = rect.get(0);
            double y0 = rect.get(1);
            double x1 = rect.get(2);
            double y1 = rect.get(3);
            require(x0 >= pageX0 && y0 >= pageY0 && x1 > x0 && y1 > y0);
            require(x1 <= pageX1 && y1 <= pageY1);
        }
    }

    private static boolean sameDimension(double actual, double expected) {
        return Math.abs(actual - expected) <= 1e-6 * Math.max(1.0, Math.abs(expected));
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
