package com.example.pdfexporter.dto;

/**
 * Defines a section in the report to be generated from a database query.
 * Contains no static table or column dependencies; any valid SQL query can be supplied.
 */
public record SectionQueryRequest(
        String heading,
        String subtitle,
        String query,
        boolean startOnNewPage
) {
    public SectionQueryRequest(String heading, String query) {
        this(heading, null, query, true);
    }
}
