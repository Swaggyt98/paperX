package com.paperx.paper;

import java.util.List;

public record PdfLocation(
        Integer pageNo,
        List<Double> pageBox,
        Double pageWidth,
        Double pageHeight,
        Integer sourceRotation,
        List<List<Double>> lineRects
) {
}
