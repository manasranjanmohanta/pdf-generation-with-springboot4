package com.example.pdfexporter;

import com.example.pdfexporter.controller.PdfReportController;
import com.example.pdfexporter.dto.*;
import com.example.pdfexporter.service.DatabaseQueryService;
import com.example.pdfexporter.service.PdfExportService;
import com.google.gson.JsonObject;
import com.itextpdf.text.pdf.PdfReader;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

/**
 * Direct in-memory verification for dynamic queries and the 3 PDF APIs.
 */
@SpringBootTest
class PdfExporterApplicationTests {

    @Autowired
    private PdfReportController controller;

    @Autowired
    private DatabaseQueryService databaseQueryService;

    @Autowired
    private PdfExportService pdfExportService;

    @Test
    void testDynamicQueryExecution() {
        // Dynamic aggregation query without hardcoded column definitions
        String query = "SELECT department, COUNT(*) AS staff_count, AVG(salary) AS average_salary FROM employees GROUP BY department";
        List<JsonObject> records = databaseQueryService.executeQuery(query);

        Assertions.assertNotNull(records);
        Assertions.assertFalse(records.isEmpty());

        JsonObject row = records.get(0);
        Assertions.assertTrue(row.has("department"));
        Assertions.assertTrue(row.has("staff_count"));
        Assertions.assertTrue(row.has("average_salary"));
    }

    @Test
    void testApi1SavePdfFileLocally() throws IOException {
        Path tempTarget = Files.createTempFile("test_export_", ".pdf");
        tempTarget.toFile().deleteOnExit();

        ReportGenerationRequest req = new ReportGenerationRequest(
                "LOCAL SAVE TEST",
                List.of(new SectionQueryRequest("SECTION 1", "SELECT id, first_name, email FROM employees LIMIT 5")),
                tempTarget.toAbsolutePath().toString(),
                false
        );

        ResponseEntity<SavePdfResponse> response = controller.savePdfToLocalDrive(req);

        Assertions.assertEquals(HttpStatus.OK, response.getStatusCode());
        Assertions.assertNotNull(response.getBody());
        Assertions.assertEquals("SUCCESS", response.getBody().status());
        Assertions.assertTrue(Files.exists(tempTarget));
        Assertions.assertTrue(Files.size(tempTarget) > 0);

        byte[] savedBytes = Files.readAllBytes(tempTarget);
        Assertions.assertEquals("%PDF", new String(savedBytes, 0, 4));
    }

    @Test
    void testApi2GetPdfAsBase64String() {
        ReportGenerationRequest req = new ReportGenerationRequest(
                "BASE64 STRING TEST",
                List.of(new SectionQueryRequest("PROJECTS SUMMARY", "SELECT project_code, project_name, budget FROM projects LIMIT 5")),
                null,
                false
        );

        ResponseEntity<Base64PdfResponse> response = controller.getPdfAsBase64(req);

        Assertions.assertEquals(HttpStatus.OK, response.getStatusCode());
        Assertions.assertNotNull(response.getBody());
        Assertions.assertEquals("SUCCESS", response.getBody().status());
        Assertions.assertNotNull(response.getBody().base64());

        byte[] decoded = Base64.getDecoder().decode(response.getBody().base64());
        Assertions.assertEquals("%PDF", new String(decoded, 0, 4));
        Assertions.assertTrue(response.getBody().totalPages() >= 1);
    }

    @Test
    void testApi3DownloadPdfDirectly() throws IOException {
        // Multi-section query where section 1 has 45 rows spanning multiple pages, and section 2 appends
        ReportGenerationRequest req = new ReportGenerationRequest(
                "DIRECT PDF DOWNLOAD",
                List.of(
                        new SectionQueryRequest("EMPLOYEES DIRECTORY", "SELECT * FROM employees"),
                        new SectionQueryRequest("PROJECT DIRECTORY", "SELECT * FROM projects")
                ),
                null,
                true
        );

        ResponseEntity<byte[]> response = controller.downloadPdfDirectly(req);

        Assertions.assertEquals(HttpStatus.OK, response.getStatusCode());
        Assertions.assertNotNull(response.getBody());

        byte[] pdfBytes = response.getBody();
        Assertions.assertEquals("%PDF", new String(pdfBytes, 0, 4));

        PdfReader reader = new PdfReader(pdfBytes);
        int pages = reader.getNumberOfPages();
        reader.close();

        // 45 employee records take ~3 pages, plus 1 page for projects = ~4 pages total
        Assertions.assertTrue(pages >= 3, "Multi-section PDF must span multiple pages. Actual: " + pages);
    }
}
