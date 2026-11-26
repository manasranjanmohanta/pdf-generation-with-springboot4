package com.example.pdfexporter.service;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * Represents a section in a multi-query PDF report.
 * Each section has its own centered heading, optional subtitle, and dynamic tabular data.
 */
public record PdfReportSection(
        String heading,
        String subtitle,
        List<JsonObject> data,
        Map<String, String> customHeaders,
        boolean startOnNewPage
) {
    public PdfReportSection(String heading, String subtitle, List<JsonObject> data) {
        this(heading, subtitle, data, null, true);
    }

    public PdfReportSection(String heading, List<JsonObject> data) {
        this(heading, null, data, null, true);
    }
}
