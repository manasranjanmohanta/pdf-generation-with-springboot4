package com.example.pdfexporter.dto;

/**
 * Response returned after saving a generated PDF to the local drive (API 1).
 */
public record SavePdfResponse(
        String status,
        String message,
        String filePath,
        long fileSizeBytes,
        int totalPages
) {
}
