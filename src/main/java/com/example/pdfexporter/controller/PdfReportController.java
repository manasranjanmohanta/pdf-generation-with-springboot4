package com.example.pdfexporter.controller;

import com.example.pdfexporter.dto.*;
import com.example.pdfexporter.service.DatabaseQueryService;
import com.example.pdfexporter.service.PdfExportService;
import com.example.pdfexporter.service.PdfReportSection;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Controller exposing the 3 required APIs for dynamic PDF generation:
 * 1. POST /api/pdf/save     - Saves the generated PDF file to the local drive
 * 2. POST /api/pdf/base64   - Returns the generated PDF as a Base64-encoded string
 * 3. POST /api/pdf/download - Returns the generated PDF file directly (binary/inline stream)
 */
@RestController
@RequestMapping("/api/pdf")
public class PdfReportController {

    private static final Logger log = LoggerFactory.getLogger(PdfReportController.class);

    private final DatabaseQueryService databaseQueryService;
    private final PdfExportService pdfExportService;

    public PdfReportController(DatabaseQueryService databaseQueryService, PdfExportService pdfExportService) {
        this.databaseQueryService = databaseQueryService;
        this.pdfExportService = pdfExportService;
    }

    /**
     * API 1: Generates the PDF and saves it directly to a local drive path.
     *
     * @param request Payload containing one or more query-driven sections and optional outputFilePath.
     * @return SavePdfResponse containing status, saved file path, size, and page count.
     */
    @PostMapping(value = "/save", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SavePdfResponse> savePdfToLocalDrive(@RequestBody ReportGenerationRequest request) throws IOException {
        log.info("API 1 called: /api/pdf/save with {} section(s)", request.sections() != null ? request.sections().size() : 0);

        byte[] pdfBytes = generatePdfFromRequest(request);
        Path savedPath = pdfExportService.savePdfToFile(pdfBytes, request.outputFilePath());
        int totalPages = pdfExportService.getPageCount(pdfBytes);

        SavePdfResponse response = new SavePdfResponse(
                "SUCCESS",
                "PDF file saved successfully to local drive",
                savedPath.toAbsolutePath().toString(),
                Files.size(savedPath),
                totalPages
        );

        return ResponseEntity.ok(response);
    }

    /**
     * API 2: Generates the PDF and returns it as a Base64 string with metadata.
     *
     * @param request Payload containing one or more query-driven sections.
     * @return Base64PdfResponse with base64 string, total pages, and file size.
     */
    @PostMapping(value = "/base64", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Base64PdfResponse> getPdfAsBase64(@RequestBody ReportGenerationRequest request) {
        log.info("API 2 called: /api/pdf/base64 with {} section(s)", request.sections() != null ? request.sections().size() : 0);

        byte[] pdfBytes = generatePdfFromRequest(request);
        String base64String = pdfExportService.encodeToBase64(pdfBytes);
        int totalPages = pdfExportService.getPageCount(pdfBytes);

        String filename = (request.documentTitle() != null && !request.documentTitle().isBlank())
                ? request.documentTitle().toLowerCase().replaceAll("\\s+", "_") + ".pdf"
                : "generated_report.pdf";

        Base64PdfResponse response = new Base64PdfResponse(
                "SUCCESS",
                filename,
                base64String,
                pdfBytes.length,
                totalPages
        );

        return ResponseEntity.ok(response);
    }

    /**
     * API 3: Generates and returns the PDF file directly (for browser preview or download).
     *
     * @param request Payload containing one or more query-driven sections.
     * @return PDF binary byte array with application/pdf Content-Type.
     */
    @PostMapping(value = "/download", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadPdfDirectly(@RequestBody ReportGenerationRequest request) {
        log.info("API 3 called: POST /api/pdf/download with {} section(s)", request.sections() != null ? request.sections().size() : 0);

        byte[] pdfBytes = generatePdfFromRequest(request);
        String filename = (request.documentTitle() != null && !request.documentTitle().isBlank())
                ? request.documentTitle().toLowerCase().replaceAll("\\s+", "_") + ".pdf"
                : "report.pdf";

        return buildPdfResponse(pdfBytes, filename, request.inline());
    }

    /**
     * Convenience GET endpoint for API 3: Allows immediate browser testing with query params.
     *
     * @param heading Section heading (centered).
     * @param query   SQL query to execute against the database.
     * @param inline  True to view inline in browser, false to download as attachment.
     * @return Direct PDF file.
     */
    @GetMapping(value = "/download", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadPdfViaGet(
            @RequestParam(defaultValue = "DATABASE QUERY REPORT") String heading,
            @RequestParam(defaultValue = "SELECT * FROM employees") String query,
            @RequestParam(defaultValue = "true") boolean inline) {
        log.info("API 3 called: GET /api/pdf/download query='{}'", query);

        List<SectionQueryRequest> sections = List.of(new SectionQueryRequest(heading, query));
        ReportGenerationRequest request = new ReportGenerationRequest(heading, sections, null, inline);

        byte[] pdfBytes = generatePdfFromRequest(request);
        return buildPdfResponse(pdfBytes, "query_report.pdf", inline);
    }

    /**
     * Helper to execute dynamic queries for all sections and generate the combined multi-section PDF.
     */
    private byte[] generatePdfFromRequest(ReportGenerationRequest request) {
        if (request == null || request.sections() == null || request.sections().isEmpty()) {
            throw new IllegalArgumentException("Request must contain at least one section with a SQL query.");
        }

        List<PdfReportSection> reportSections = new ArrayList<>();

        for (int i = 0; i < request.sections().size(); i++) {
            SectionQueryRequest secReq = request.sections().get(i);
            if (secReq.query() == null || secReq.query().isBlank()) {
                throw new IllegalArgumentException("Section " + (i + 1) + " must specify a valid SQL query.");
            }

            // 1. Dynamically execute the section's query into List<JsonObject>
            List<JsonObject> queryData = databaseQueryService.executeQuery(secReq.query());

            // 2. Build the section model with centered heading and auto-derived headers
            String heading = (secReq.heading() != null && !secReq.heading().isBlank())
                    ? secReq.heading()
                    : "QUERY RESULT SECTION " + (i + 1);

            String subtitle = (secReq.subtitle() != null)
                    ? secReq.subtitle()
                    : "Records retrieved: " + queryData.size();

            // First section always starts on page 1; subsequent sections honor startOnNewPage
            boolean startOnNewPage = (i > 0) && secReq.startOnNewPage();

            reportSections.add(new PdfReportSection(heading, subtitle, queryData, null, startOnNewPage));
        }

        // 3. Generate the unified PDF with continuous pagination
        return pdfExportService.generateMultiSectionPdf(reportSections);
    }

    /**
     * Constructs standard HTTP headers for PDF responses.
     */
    private ResponseEntity<byte[]> buildPdfResponse(byte[] pdfBytes, String filename, boolean inline) {
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(filename)
                .build();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(disposition);
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentLength(pdfBytes.length);

        return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);
    }
}
