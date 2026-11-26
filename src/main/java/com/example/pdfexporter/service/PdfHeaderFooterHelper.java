package com.example.pdfexporter.service;

import com.itextpdf.text.*;
import com.itextpdf.text.pdf.*;

/**
 * Event helper to render page numbers and header/footer accents.
 */
public class PdfHeaderFooterHelper extends PdfPageEventHelper {

    private final Font footerFont = FontFactory.getFont(FontFactory.HELVETICA, 8, new BaseColor(148, 163, 184)); // Slate 400
    private PdfTemplate totalPagesTemplate;

    @Override
    public void onOpenDocument(PdfWriter writer, Document document) {
        totalPagesTemplate = writer.getDirectContent().createTemplate(30, 16);
    }

    @Override
    public void onEndPage(PdfWriter writer, Document document) {
        PdfContentByte cb = writer.getDirectContent();
        
        // Draw subtle footer line
        cb.setColorStroke(new BaseColor(226, 232, 240)); // Slate 200
        cb.setLineWidth(0.75f);
        cb.moveTo(document.left(), document.bottom() - 10);
        cb.lineTo(document.right(), document.bottom() - 10);
        cb.stroke();

        // Footer text: centered page number
        String pageText = String.format("Page %d of ", writer.getPageNumber());
        float centerX = (document.left() + document.right()) / 2f;

        ColumnText.showTextAligned(
                cb,
                Element.ALIGN_RIGHT,
                new Phrase(pageText, footerFont),
                centerX,
                document.bottom() - 22,
                0
        );

        // Append total page count template
        cb.addTemplate(totalPagesTemplate, centerX, document.bottom() - 22);
    }

    @Override
    public void onCloseDocument(PdfWriter writer, Document document) {
        ColumnText.showTextAligned(
                totalPagesTemplate,
                Element.ALIGN_LEFT,
                new Phrase(String.valueOf(writer.getPageNumber()), footerFont),
                2,
                0,
                0
        );
    }
}
