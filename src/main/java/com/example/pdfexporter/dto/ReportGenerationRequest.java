package com.example.pdfexporter.dto;

import java.util.List;

/**
 * Request payload to generate a PDF report containing one or more query-driven sections.
 */
public record ReportGenerationRequest(
        String documentTitle,
        List<SectionQueryRequest> sections,
        String outputFilePath,
        boolean inline
) {
    public ReportGenerationRequest(List<SectionQueryRequest> sections) {
        this(null, sections, null, true);
    }
}
