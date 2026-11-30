package com.truedue.lms.common.pdf;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Shared OpenPDF document layout and HTTP streaming helpers for LMS financial documents.
 */
public final class PdfDocumentSupport {

    private static final Font BRAND_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, Color.WHITE);
    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, new Color(15, 23, 42));
    private static final Font SECTION_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, new Color(30, 58, 138));
    private static final Font LABEL_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, new Color(51, 65, 85));
    private static final Font BODY_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(15, 23, 42));
    private static final Font TABLE_HEADER_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
    private static final Font MUTED_FONT = FontFactory.getFont(FontFactory.HELVETICA, 8, new Color(100, 116, 139));

    private static final Color BRAND_NAVY = new Color(15, 42, 86);
    private static final Color HEADER_SLATE = new Color(30, 58, 138);
    private static final Color ZEBRA_BG = new Color(248, 250, 252);
    private static final Color BORDER_GRAY = new Color(203, 213, 225);

    private static final DateTimeFormatter UTC_TS_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private PdfDocumentSupport() {
    }

    public record KeyValueRow(String label, String value) {
    }

    public static byte[] buildDocument(
            String documentTitle,
            String subtitle,
            Instant generatedAt,
            Consumer<Document> bodyRenderer
    ) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 36, 36);
        PdfWriter.getInstance(document, output);
        document.open();

        addHeaderBanner(document, documentTitle, subtitle, generatedAt);
        bodyRenderer.accept(document);
        addFooterNote(document);

        document.close();
        return output.toByteArray();
    }

    public static void addKeyValueSection(Document document, String heading, List<KeyValueRow> rows) {
        addSectionHeading(document, heading);
        PdfPTable table = new PdfPTable(2);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{34f, 66f});
        table.setSpacingAfter(12f);

        boolean alternate = false;
        for (KeyValueRow row : rows) {
            Color bg = alternate ? ZEBRA_BG : Color.WHITE;
            table.addCell(styledCell(safe(row.label()), LABEL_FONT, bg, Element.ALIGN_LEFT));
            table.addCell(styledCell(safe(row.value()), BODY_FONT, bg, Element.ALIGN_LEFT));
            alternate = !alternate;
        }
        document.add(table);
    }

    public static void addDataTable(
            Document document,
            String heading,
            List<String> headers,
            List<List<String>> rows,
            float[] widths
    ) {
        addSectionHeading(document, heading);
        PdfPTable table = new PdfPTable(headers.size());
        table.setWidthPercentage(100);
        if (widths != null && widths.length == headers.size()) {
            table.setWidths(widths);
        }
        table.setHeaderRows(1);
        table.setSpacingAfter(12f);

        for (String header : headers) {
            PdfPCell headerCell = new PdfPCell(new Phrase(safe(header), TABLE_HEADER_FONT));
            headerCell.setBackgroundColor(HEADER_SLATE);
            headerCell.setBorderColor(BORDER_GRAY);
            headerCell.setPadding(6f);
            headerCell.setHorizontalAlignment(Element.ALIGN_LEFT);
            table.addCell(headerCell);
        }

        if (rows.isEmpty()) {
            PdfPCell emptyCell = new PdfPCell(new Phrase("No records available.", MUTED_FONT));
            emptyCell.setColspan(headers.size());
            emptyCell.setBorderColor(BORDER_GRAY);
            emptyCell.setPadding(8f);
            table.addCell(emptyCell);
        } else {
            boolean alternate = false;
            for (List<String> row : rows) {
                Color bg = alternate ? ZEBRA_BG : Color.WHITE;
                for (int i = 0; i < headers.size(); i++) {
                    String value = i < row.size() ? row.get(i) : "";
                    table.addCell(styledCell(safe(value), BODY_FONT, bg, Element.ALIGN_LEFT));
                }
                alternate = !alternate;
            }
        }
        document.add(table);
    }

    public static void addParagraph(Document document, String text) {
        Paragraph paragraph = new Paragraph(safe(text), BODY_FONT);
        paragraph.setSpacingAfter(8f);
        document.add(paragraph);
    }

    public static void addSectionHeading(Document document, String heading) {
        Paragraph section = new Paragraph(safe(heading), SECTION_FONT);
        section.setSpacingBefore(6f);
        section.setSpacingAfter(6f);
        document.add(section);
    }

    public static ResponseEntity<byte[]> pdfResponse(byte[] pdfBytes, String rawFilename) {
        String safeName = (rawFilename == null || rawFilename.isBlank() ? "document.pdf" : rawFilename)
                .replaceAll("[^A-Za-z0-9._-]", "_");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment().filename(safeName).build());
        headers.setCacheControl("no-store");
        headers.setContentLength(pdfBytes.length);
        return ResponseEntity.ok().headers(headers).body(pdfBytes);
    }

    public static String money(BigDecimal value) {
        if (value == null) {
            return "0.00";
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    public static String formatTimestamp(Instant timestamp) {
        return timestamp == null ? "-" : UTC_TS_FORMAT.format(timestamp);
    }

    public static String safe(String value) {
        return value == null || value.isBlank() ? "-" : value.trim();
    }

    private static void addHeaderBanner(
            Document document,
            String documentTitle,
            String subtitle,
            Instant generatedAt
    ) {
        PdfPTable banner = new PdfPTable(1);
        banner.setWidthPercentage(100);
        banner.setSpacingAfter(12f);

        PdfPCell cell = new PdfPCell(new Phrase("TrueDue Digital Lending Platform", BRAND_FONT));
        cell.setBackgroundColor(BRAND_NAVY);
        cell.setBorderWidth(0);
        cell.setPadding(10f);
        banner.addCell(cell);
        document.add(banner);

        Paragraph titlePara = new Paragraph(safe(documentTitle), TITLE_FONT);
        titlePara.setSpacingAfter(3f);
        document.add(titlePara);

        Paragraph metaPara = new Paragraph(
                safe(subtitle) + "  |  Generated: " + formatTimestamp(generatedAt),
                MUTED_FONT
        );
        metaPara.setSpacingAfter(10f);
        document.add(metaPara);
    }

    private static void addFooterNote(Document document) {
        Paragraph footer = new Paragraph(
                "System-generated financial statement from TrueDue LMS. Figures are rounded HALF_UP to 2 decimal places.",
                MUTED_FONT
        );
        footer.setSpacingBefore(10f);
        document.add(footer);
    }

    private static PdfPCell styledCell(String text, Font font, Color bg, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(bg);
        cell.setBorderColor(BORDER_GRAY);
        cell.setPadding(5.5f);
        cell.setHorizontalAlignment(alignment);
        return cell;
    }
}
