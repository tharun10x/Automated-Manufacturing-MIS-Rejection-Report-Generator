package com.sakthi.mis.report;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import com.lowagie.text.pdf.draw.LineSeparator;
import com.sakthi.mis.report.ReportDocument.Kpi;
import com.sakthi.mis.report.ReportDocument.Section;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Renders a {@link ReportDocument} as a print-ready A4 landscape PDF with header, page numbers and sign-off block. */
@Component
public class PdfReportWriter {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd-MMM-yy");

    // Export palette from design.md (Exports section)
    private static final Color CHARCOAL = new Color(0x3A, 0x3A, 0x3A);   // header fill, title and headings
    private static final Color HEADER_INK = new Color(0xFF, 0xFF, 0xFF); // header text
    private static final Color TITLE_RULE = new Color(0xFF, 0x7B, 0x21); // rule under the title block
    private static final Color MUTED = new Color(0x5F, 0x5F, 0x5F);
    private static final Color ALERT_BG = new Color(0xFD, 0xEC, 0xEA);
    private static final Color ALERT_FG = new Color(0xB4, 0x23, 0x18);
    private static final Color STRIPE = new Color(0xF5, 0xF5, 0xF4);
    private static final Color RULE = new Color(0xD8, 0xD8, 0xD8);

    private static final Font F_COMPANY = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, MUTED);
    private static final Font F_TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, CHARCOAL);
    private static final Font F_META = FontFactory.getFont(FontFactory.HELVETICA, 9, MUTED);
    private static final Font F_H2 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, CHARCOAL);
    private static final Font F_BODY = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.BLACK);
    private static final Font F_TH = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, HEADER_INK);
    private static final Font F_TD = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, Color.BLACK);
    private static final Font F_TD_ALERT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, ALERT_FG);
    private static final Font F_KPI_LABEL = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, MUTED);
    private static final Font F_KPI_VALUE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, Color.BLACK);
    private static final Font F_KPI_ALERT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, ALERT_FG);

    public void write(ReportDocument doc, OutputStream out) throws IOException {
        Document pdf = new Document(PageSize.A4.rotate(), 28, 28, 36, 36);
        try {
            PdfWriter writer = PdfWriter.getInstance(pdf, out);
            writer.setPageEvent(new Footer(doc));
            pdf.addTitle(doc.title());
            pdf.open();

            pdf.add(new Paragraph(doc.company() + "  |  " + doc.plant(), F_COMPANY));
            pdf.add(new Paragraph(doc.title(), F_TITLE));
            pdf.add(new Paragraph("Period: " + doc.period() + "     " + doc.filters()
                    + "     Generated: " + doc.generatedAt().format(STAMP), F_META));
            if (doc.approvedAt() == null) {
                pdf.add(new Paragraph("DRAFT - pending approval", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, ALERT_FG)));
            }
            pdf.add(new Chunk(new LineSeparator(2f, 100f, TITLE_RULE, Element.ALIGN_LEFT, -4f)));
            pdf.add(spacer(6));

            pdf.add(kpiTable(doc.kpis()));
            pdf.add(spacer(8));

            pdf.add(new Paragraph("Summary", F_H2));
            com.lowagie.text.List bullets = new com.lowagie.text.List(false, 10);
            bullets.setListSymbol("•");
            for (String line : doc.summary()) bullets.add(new ListItem(line, F_BODY));
            pdf.add(bullets);

            for (Section s : doc.sections()) {
                Paragraph h = new Paragraph(s.heading(), F_H2);
                h.setSpacingBefore(10);
                h.setSpacingAfter(3);
                pdf.add(h);
                if (s.note() != null) pdf.add(new Paragraph(s.note(), F_META));
                pdf.add(sectionTable(s));
            }

            Paragraph rh = new Paragraph("Remarks / corrective actions", F_H2);
            rh.setSpacingBefore(12);
            pdf.add(rh);
            pdf.add(new Paragraph(doc.remarks() == null || doc.remarks().isBlank() ? "-" : doc.remarks(), F_BODY));
            pdf.add(spacer(16));
            pdf.add(signOff(doc));
        } catch (DocumentException e) {
            throw new IOException("Could not build PDF: " + e.getMessage(), e);
        } finally {
            if (pdf.isOpen()) pdf.close();
        }
    }

    private PdfPTable kpiTable(List<Kpi> kpis) {
        int cols = Math.max(1, Math.min(kpis.size(), 6));
        PdfPTable t = new PdfPTable(cols);
        t.setWidthPercentage(100);
        for (Kpi k : kpis) {
            PdfPCell c = new PdfPCell();
            c.setBorderColor(RULE);
            c.setPadding(6);
            c.addElement(new Paragraph(k.label().toUpperCase(Locale.ENGLISH), F_KPI_LABEL));
            c.addElement(new Paragraph(k.value(), k.alert() ? F_KPI_ALERT : F_KPI_VALUE));
            if (k.delta() != null) c.addElement(new Paragraph(k.delta(), F_META));
            t.addCell(c);
        }
        t.completeRow();
        return t;
    }

    private PdfPTable sectionTable(Section s) {
        PdfPTable t = new PdfPTable(s.columns().size());
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        for (String col : s.columns()) {
            PdfPCell c = new PdfPCell(new Phrase(col, F_TH));
            c.setBackgroundColor(CHARCOAL);
            c.setBorderColor(CHARCOAL);
            c.setPadding(4);
            t.addCell(c);
        }
        if (s.rows().isEmpty()) {
            PdfPCell c = new PdfPCell(new Phrase("No data for this period", F_META));
            c.setColspan(s.columns().size());
            c.setPadding(4);
            t.addCell(c);
            return t;
        }
        for (int i = 0; i < s.rows().size(); i++) {
            boolean alert = s.alertRows().contains(i);
            for (Object v : s.rows().get(i)) {
                PdfPCell c = new PdfPCell(new Phrase(format(v), alert ? F_TD_ALERT : F_TD));
                c.setPadding(3.5f);
                c.setBorderColor(RULE);
                if (alert) c.setBackgroundColor(ALERT_BG);
                else if (i % 2 == 1) c.setBackgroundColor(STRIPE);
                if (v instanceof Number) c.setHorizontalAlignment(Element.ALIGN_RIGHT);
                t.addCell(c);
            }
        }
        return t;
    }

    private PdfPTable signOff(ReportDocument doc) {
        PdfPTable t = new PdfPTable(2);
        t.setWidthPercentage(70);
        t.setHorizontalAlignment(Element.ALIGN_LEFT);
        t.addCell(signCell("Prepared by", doc.preparedBy(), null));
        t.addCell(signCell("Approved by", doc.approvedBy(),
                doc.approvedAt() == null ? "Pending" : doc.approvedAt().format(STAMP)));
        return t;
    }

    private PdfPCell signCell(String label, String name, String when) {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.TOP);
        c.setBorderColor(MUTED);
        c.setPaddingTop(4);
        c.addElement(new Paragraph(label, F_META));
        c.addElement(new Paragraph(name == null ? " " : name, F_BODY));
        if (when != null) c.addElement(new Paragraph(when, F_META));
        return c;
    }

    private static String format(Object v) {
        return switch (v) {
            case null -> "";
            case Double d -> String.format(Locale.ENGLISH, "%.2f%%", d);
            case BigDecimal b -> String.format(Locale.ENGLISH, "%,.2f", b);
            case Number n -> String.format(Locale.ENGLISH, "%,d", n.longValue());
            case LocalDate d -> d.format(DAY);
            default -> v.toString();
        };
    }

    private static Paragraph spacer(float height) {
        Paragraph p = new Paragraph(" ");
        p.setLeading(height);
        return p;
    }

    /** Footer on every page: report title on the left, page number on the right. */
    private static final class Footer extends PdfPageEventHelper {
        private final ReportDocument doc;

        Footer(ReportDocument doc) {
            this.doc = doc;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            float y = document.bottom() - 18;
            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT,
                    new Phrase(doc.company() + " - " + doc.title() + " - " + doc.period(), F_META), document.left(), y, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                    new Phrase("Page " + writer.getPageNumber(), F_META), document.right(), y, 0);
        }
    }
}
