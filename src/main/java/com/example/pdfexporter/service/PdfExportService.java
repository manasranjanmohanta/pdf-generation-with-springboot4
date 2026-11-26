package com.example.pdfexporter.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.itextpdf.text.*;
import com.itextpdf.text.pdf.PdfCopy;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.PdfWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Service to dynamically generate styled PDF documents from List&lt;JsonObject&gt;.
 * Features:
 * - Centered document and section headings
 * - 100% dynamic column header derivation (no static column definitions)
 * - Multi-section support with automatic page breaks and continuous pagination
 * - Repeating headers across multi-page tables
 * - Saving directly to local disk (API 1)
 * - Base64 encoding (API 2)
 * - Direct byte array delivery (API 3)
 */
@Service
public class PdfExportService {

    private static final Logger log = LoggerFactory.getLogger(PdfExportService.class);

    // Styling Palette
    private static final BaseColor PRIMARY_COLOR = new BaseColor(37, 99, 235);    // Blue 600
    private static final BaseColor HEADER_TEXT_COLOR = BaseColor.WHITE;
    private static final BaseColor TITLE_COLOR = new BaseColor(30, 41, 59);       // Slate 800
    private static final BaseColor SUBTITLE_COLOR = new BaseColor(100, 116, 139); // Slate 500
    private static final BaseColor ROW_EVEN_COLOR = BaseColor.WHITE;
    private static final BaseColor ROW_ODD_COLOR = new BaseColor(248, 250, 252);  // Slate 50
    private static final BaseColor BORDER_COLOR = new BaseColor(226, 232, 240);   // Slate 200
    private static final BaseColor CELL_TEXT_COLOR = new BaseColor(30, 41, 59);   // Slate 800

    // Typography
    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, TITLE_COLOR);
    private static final Font SUBTITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA, 10, SUBTITLE_COLOR);
    private static final Font HEADER_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, HEADER_TEXT_COLOR);
    private static final Font CELL_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9, CELL_TEXT_COLOR);
    private static final Font NO_DATA_FONT = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 11, SUBTITLE_COLOR);

    /**
     * Generates a single-section PDF with centered heading and dynamic table.
     *
     * @param heading Centered document heading.
     * @param data    List of JsonObject items from the database query.
     * @return Generated PDF content as byte array.
     */
    public byte[] generatePdf(String heading, List<JsonObject> data) {
        String subtitle = "Generated on: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                + " | Total Records: " + (data != null ? data.size() : 0);
        return generatePdf(heading, subtitle, data);
    }

    /**
     * Generates a single-section PDF with custom subtitle.
     */
    public byte[] generatePdf(String heading, String subtitle, List<JsonObject> data) {
        PdfReportSection singleSection = new PdfReportSection(heading, subtitle, data, null, false);
        return generateMultiSectionPdf(List.of(singleSection));
    }

    /**
     * Generates a multi-section PDF document.
     * Each section corresponds to a database query result.
     * Every section features a centered heading and a dynamic table with auto-derived headers.
     *
     * @param sections Ordered list of sections to render.
     * @return PDF byte array with continuous pagination.
     */
    public byte[] generateMultiSectionPdf(List<PdfReportSection> sections) {
        if (sections == null || sections.isEmpty()) {
            throw new IllegalArgumentException("At least one report section must be provided.");
        }

        log.info("Generating multi-section PDF report with {} section(s)", sections.size());

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            // Default to Landscape A4 for optimal tabular display
            Document document = new Document(PageSize.A4.rotate(), 36, 36, 40, 40);
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new PdfHeaderFooterHelper());

            document.open();

            for (int i = 0; i < sections.size(); i++) {
                PdfReportSection section = sections.get(i);
                log.debug("Rendering section {}/{}: '{}'", i + 1, sections.size(), section.heading());

                // Break to a new page for subsequent sections if requested
                if (i > 0 && section.startOnNewPage()) {
                    document.newPage();
                }

                // 1. Centered Section Heading and Subtitle
                addCenteredHeading(document, section.heading(), section.subtitle());

                // 2. Tabular Data with auto-detected headers
                if (section.data() == null || section.data().isEmpty()) {
                    addNoDataMessage(document);
                } else {
                    Map<String, String> effectiveHeaders = resolveHeaders(section.data(), section.customHeaders());
                    addTable(document, section.data(), effectiveHeaders);
                }
            }

            document.close();
            byte[] pdfBytes = out.toByteArray();
            log.info("PDF generated successfully. Size: {} bytes, Pages: {}", pdfBytes.length, getPageCount(pdfBytes));
            return pdfBytes;
        } catch (Exception e) {
            log.error("Failed to generate multi-section PDF: {}", e.getMessage(), e);
            throw new RuntimeException("Error occurred while generating PDF: " + e.getMessage(), e);
        }
    }

    /**
     * Saves a PDF byte array to a specified file path on the local drive (API 1).
     *
     * @param pdfBytes     PDF binary content.
     * @param targetPathStr Target file system path. If null or blank, saves to a default scratch directory.
     * @return Path pointing to the saved file.
     * @throws IOException If file writing fails.
     */
    public Path savePdfToFile(byte[] pdfBytes, String targetPathStr) throws IOException {
        Path targetPath;
        if (targetPathStr == null || targetPathStr.isBlank()) {
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            targetPath = Paths.get(System.getProperty("user.dir"), "exports", "report_" + timestamp + ".pdf");
        } else {
            targetPath = Paths.get(targetPathStr).toAbsolutePath().normalize();
        }

        // Ensure parent directories exist
        if (targetPath.getParent() != null) {
            Files.createDirectories(targetPath.getParent());
        }

        log.info("Saving generated PDF to local drive: {}", targetPath);
        Files.write(targetPath, pdfBytes);
        log.info("PDF saved successfully. File size: {} bytes", Files.size(targetPath));

        return targetPath;
    }

    /**
     * Converts a PDF byte array into a Base64-encoded string (API 2).
     *
     * @param pdfBytes PDF binary content.
     * @return Base64 encoded string representation.
     */
    public String encodeToBase64(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            return "";
        }
        return Base64.getEncoder().encodeToString(pdfBytes);
    }

    /**
     * Helper to read the total page count from a generated PDF byte array.
     *
     * @param pdfBytes PDF content.
     * @return Total number of pages.
     */
    public int getPageCount(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0) return 0;
        try {
            PdfReader reader = new PdfReader(pdfBytes);
            int count = reader.getNumberOfPages();
            reader.close();
            return count;
        } catch (Exception e) {
            log.warn("Could not determine page count from PDF bytes: {}", e.getMessage());
            return 1;
        }
    }

    /**
     * Appends a new section to an existing PDF byte array.
     */
    public byte[] appendSectionToExistingPdf(byte[] existingPdfBytes, String sectionHeading, String sectionSubtitle, List<JsonObject> sectionData) {
        if (existingPdfBytes == null || existingPdfBytes.length == 0) {
            return generatePdf(sectionHeading, sectionSubtitle, sectionData);
        }
        byte[] newSectionPdf = generatePdf(sectionHeading, sectionSubtitle, sectionData);
        return mergePdfs(List.of(existingPdfBytes, newSectionPdf));
    }

    /**
     * Merges multiple PDF byte arrays in sequence using PdfCopy.
     */
    public byte[] mergePdfs(List<byte[]> pdfList) {
        if (pdfList == null || pdfList.isEmpty()) {
            return new byte[0];
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document();
            PdfCopy copy = new PdfCopy(document, baos);
            document.open();

            for (byte[] pdfBytes : pdfList) {
                if (pdfBytes == null || pdfBytes.length == 0) continue;
                PdfReader reader = new PdfReader(pdfBytes);
                int numberOfPages = reader.getNumberOfPages();
                for (int page = 1; page <= numberOfPages; page++) {
                    copy.addPage(copy.getImportedPage(reader, page));
                }
                copy.freeReader(reader);
                reader.close();
            }

            document.close();
            return baos.toByteArray();
        } catch (Exception e) {
            log.error("Failed to merge PDF documents: {}", e.getMessage(), e);
            throw new RuntimeException("Error merging PDF documents: " + e.getMessage(), e);
        }
    }

    /**
     * Adds centered heading and centered subtitle.
     */
    private void addCenteredHeading(Document document, String heading, String subtitle) throws DocumentException {
        // PDF Section Heading (Centered)
        Paragraph titleParagraph = new Paragraph(heading != null && !heading.isBlank() ? heading : "DATA REPORT", TITLE_FONT);
        titleParagraph.setAlignment(Element.ALIGN_CENTER); // << Explicitly centered
        titleParagraph.setSpacingBefore(10f);
        titleParagraph.setSpacingAfter(4f);
        document.add(titleParagraph);

        // PDF Subtitle (Centered)
        if (subtitle != null && !subtitle.isBlank()) {
            Paragraph subtitleParagraph = new Paragraph(subtitle, SUBTITLE_FONT);
            subtitleParagraph.setAlignment(Element.ALIGN_CENTER); // << Explicitly centered
            subtitleParagraph.setSpacingAfter(18f);
            document.add(subtitleParagraph);
        }
    }

    /**
     * Creates and adds the table with dynamic headers and formatted rows.
     */
    private void addTable(Document document, List<JsonObject> data, Map<String, String> headers) throws DocumentException {
        int numColumns = headers.size();
        PdfPTable table = new PdfPTable(numColumns);
        table.setWidthPercentage(100f);
        table.setSpacingBefore(10f);
        table.setSpacingAfter(15f);

        // Repeat header row automatically when table spans across multiple pages!
        table.setHeaderRows(1);

        // Dynamic Header Row
        for (String headerLabel : headers.values()) {
            PdfPCell headerCell = new PdfPCell(new Phrase(headerLabel, HEADER_FONT));
            headerCell.setBackgroundColor(PRIMARY_COLOR);
            headerCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            headerCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            headerCell.setPaddingTop(8f);
            headerCell.setPaddingBottom(8f);
            headerCell.setPaddingLeft(6f);
            headerCell.setPaddingRight(6f);
            headerCell.setBorderColor(new BaseColor(29, 78, 216));
            headerCell.setBorderWidth(1f);
            table.addCell(headerCell);
        }

        // Data Rows with alternating zebra colors
        List<String> jsonKeys = new ArrayList<>(headers.keySet());
        int rowIndex = 0;

        for (JsonObject jsonObject : data) {
            BaseColor rowBackground = (rowIndex % 2 == 0) ? ROW_EVEN_COLOR : ROW_ODD_COLOR;

            for (String key : jsonKeys) {
                String cellText = extractCellValue(jsonObject, key);
                PdfPCell cell = new PdfPCell(new Phrase(cellText, CELL_FONT));
                cell.setBackgroundColor(rowBackground);
                cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                cell.setPaddingTop(6f);
                cell.setPaddingBottom(6f);
                cell.setPaddingLeft(6f);
                cell.setPaddingRight(6f);
                cell.setBorderColor(BORDER_COLOR);
                cell.setBorderWidth(0.5f);

                // Align numbers and short codes to center, general text to left
                if (isNumeric(cellText) || "id".equalsIgnoreCase(key) || "status".equalsIgnoreCase(key) || key.toLowerCase().endsWith("_code")) {
                    cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                } else {
                    cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                }

                table.addCell(cell);
            }
            rowIndex++;
        }

        document.add(table);
    }

    /**
     * Extracts display string from JsonObject safely.
     */
    private String extractCellValue(JsonObject jsonObject, String key) {
        if (jsonObject == null || !jsonObject.has(key)) {
            return "-";
        }
        JsonElement element = jsonObject.get(key);
        if (element == null || element.isJsonNull()) {
            return "-";
        }
        if (element.isJsonPrimitive()) {
            return element.getAsString();
        }
        return element.toString();
    }

    /**
     * Resolves headers map dynamically from JsonObject keys across the records.
     */
    private Map<String, String> resolveHeaders(List<JsonObject> data, Map<String, String> userHeaders) {
        if (userHeaders != null && !userHeaders.isEmpty()) {
            return userHeaders;
        }

        Map<String, String> autoHeaders = new LinkedHashMap<>();
        if (data != null && !data.isEmpty()) {
            Set<String> allKeys = new LinkedHashSet<>();
            for (JsonObject obj : data) {
                if (obj != null) {
                    allKeys.addAll(obj.keySet());
                }
            }
            for (String key : allKeys) {
                autoHeaders.put(key, toReadableHeader(key));
            }
        } else {
            autoHeaders.put("info", "Information");
        }
        return autoHeaders;
    }

    /**
     * Converts a database column / JSON key into Title Case without hardcoding.
     */
    private String toReadableHeader(String key) {
        if (key == null || key.isBlank()) return "";
        String spaced = key.replaceAll("(?<=[a-z])(?=[A-Z])", " ");
        spaced = spaced.replace('_', ' ').replace('-', ' ');
        String[] words = spaced.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (!word.isEmpty()) {
                sb.append(Character.toUpperCase(word.charAt(0)));
                if (word.length() > 1) {
                    sb.append(word.substring(1).toLowerCase());
                }
                sb.append(" ");
            }
        }
        return sb.toString().trim();
    }

    private boolean isNumeric(String str) {
        if (str == null || str.isBlank()) return false;
        return str.matches("-?\\d+(\\.\\d+)?");
    }

    private void addNoDataMessage(Document document) throws DocumentException {
        Paragraph noData = new Paragraph("No records found for this query.", NO_DATA_FONT);
        noData.setAlignment(Element.ALIGN_CENTER);
        noData.setSpacingBefore(30f);
        document.add(noData);
    }
}
