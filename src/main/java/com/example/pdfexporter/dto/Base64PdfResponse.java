package com.example.pdfexporter.dto;

/**
 * Response returned when requesting the PDF as a Base64-encoded string (API 2).
 */
public record Base64PdfResponse(
        String status,
        String filename,
        String base64,
        long fileSizeBytes,
        int totalPages
) {
}
