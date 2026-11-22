package com.sakthi.mis.report;

import com.sakthi.mis.report.ReportDocument.Kpi;
import com.sakthi.mis.report.ReportDocument.Section;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Renders a {@link ReportDocument} as .xlsx: a "Report" sheet laid out like the printed report
 * (numbers stay numeric so officers can re-pivot), plus one raw sheet per table.
 */
@Component
public class ExcelReportWriter {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");

    public void write(ReportDocument doc, OutputStream out) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Styles st = new Styles(wb);
            Sheet sh = wb.createSheet("Report");
            int r = 0;

            r = text(sh, r, doc.company() + " - " + doc.plant(), st.company);
            r = text(sh, r, doc.title(), st.title);
            r = text(sh, r, "Period: " + doc.period() + "    " + doc.filters(), st.muted);
            r = text(sh, r, "Generated: " + doc.generatedAt().format(STAMP), st.muted);
            r++;

            // KPI tiles as a two-row block: labels on top, values below
            Row labels = sh.createRow(r++);
            Row values = sh.createRow(r++);
            Row deltas = sh.createRow(r++);
            for (int i = 0; i < doc.kpis().size(); i++) {
                Kpi k = doc.kpis().get(i);
                cell(labels, i, k.label(), st.kpiLabel);
                cell(values, i, k.value(), k.alert() ? st.kpiAlert : st.kpiValue);
                cell(deltas, i, k.delta() == null ? "" : k.delta(), st.muted);
            }
            r++;

            r = text(sh, r, "Summary", st.heading);
            for (String line : doc.summary()) r = text(sh, r, "• " + line, st.body);
            r++;

            int maxCols = doc.kpis().size();
            for (Section s : doc.sections()) {
                r = text(sh, r, s.heading(), st.heading);
                if (s.note() != null) r = text(sh, r, s.note(), st.muted);
                r = table(sh, r, s, st);
                maxCols = Math.max(maxCols, s.columns().size());
                r++;
            }

            r = text(sh, r, "Remarks / corrective actions", st.heading);
            r = text(sh, r, doc.remarks() == null || doc.remarks().isBlank() ? "-" : doc.remarks(), st.body);
            r++;
            Row sign = sh.createRow(r);
            cell(sign, 0, "Prepared by: " + nvl(doc.preparedBy()), st.body);
            cell(sign, 4, "Approved by: " + nvl(doc.approvedBy())
                    + (doc.approvedAt() == null ? " (DRAFT - not approved)" : " on " + doc.approvedAt().format(STAMP)), st.body);

            for (int c = 0; c < maxCols; c++) {
                sh.autoSizeColumn(c);
                sh.setColumnWidth(c, Math.min(Math.max(sh.getColumnWidth(c), 12 * 256), 40 * 256));
            }

            // raw data sheets, one per section
            for (Section s : doc.sections()) {
                String name = safeSheetName(s.heading());
                if (wb.getSheet(name) != null) continue;
                Sheet raw = wb.createSheet(name);
                table(raw, 0, s, st);
                raw.createFreezePane(0, 1);
                for (int c = 0; c < s.columns().size(); c++) raw.autoSizeColumn(c);
                if (!s.rows().isEmpty()) {
                    raw.setAutoFilter(new CellRangeAddress(0, s.rows().size(), 0, s.columns().size() - 1));
                }
            }

            sh.getPrintSetup().setLandscape(true);
            sh.getPrintSetup().setPaperSize(PrintSetup.A4_PAPERSIZE);
            sh.setFitToPage(true);
            sh.getPrintSetup().setFitWidth((short) 1);
            sh.getPrintSetup().setFitHeight((short) 0);
            wb.write(out);
        }
    }

    private int table(Sheet sh, int r, Section s, Styles st) {
        Row header = sh.createRow(r++);
        for (int c = 0; c < s.columns().size(); c++) cell(header, c, s.columns().get(c), st.header);
        if (s.rows().isEmpty()) {
            cell(sh.createRow(r++), 0, "No data for this period", st.muted);
            return r;
        }
        for (int i = 0; i < s.rows().size(); i++) {
            boolean alert = s.alertRows().contains(i);
            Row row = sh.createRow(r++);
            List<Object> values = s.rows().get(i);
            for (int c = 0; c < values.size(); c++) {
                Object v = values.get(c);
                Cell cell = row.createCell(c);
                switch (v) {
                    case null -> cell.setBlank();
                    case Double d -> { cell.setCellValue(d / 100.0); cell.setCellStyle(alert ? st.pctAlert : st.pct); }
                    case BigDecimal b -> { cell.setCellValue(b.doubleValue()); cell.setCellStyle(alert ? st.amountAlert : st.amount); }
                    case Number n -> { cell.setCellValue(n.doubleValue()); cell.setCellStyle(alert ? st.intAlert : st.integer); }
                    case LocalDate d -> { cell.setCellValue(d); cell.setCellStyle(alert ? st.dateAlert : st.date); }
                    default -> { cell.setCellValue(v.toString()); cell.setCellStyle(alert ? st.textAlert : st.text); }
                }
            }
        }
        return r;
    }

    private static int text(Sheet sh, int r, String value, CellStyle style) {
        cell(sh.createRow(r), 0, value, style);
        return r + 1;
    }

    private static void cell(Row row, int c, String value, CellStyle style) {
        Cell cell = row.createCell(c);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private static String nvl(String s) {
        return s == null ? "________________" : s;
    }

    private static String safeSheetName(String s) {
        String clean = s.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        return clean.length() > 31 ? clean.substring(0, 31) : clean;
    }

    /** All cell styles in one place so the report look can be changed here only. */
    private static final class Styles {
        final CellStyle company, title, heading, muted, body, header, kpiLabel, kpiValue, kpiAlert;
        final CellStyle text, integer, amount, pct, date, textAlert, intAlert, amountAlert, pctAlert, dateAlert;

        Styles(Workbook wb) {
            DataFormat fmt = wb.createDataFormat();
            company = font(wb, 12, true, IndexedColors.GREY_80_PERCENT);
            title = font(wb, 16, true, IndexedColors.DARK_BLUE);
            heading = font(wb, 12, true, IndexedColors.DARK_BLUE);
            muted = font(wb, 9, false, IndexedColors.GREY_50_PERCENT);
            body = font(wb, 10, false, IndexedColors.BLACK);
            kpiLabel = font(wb, 9, false, IndexedColors.GREY_50_PERCENT);
            kpiValue = font(wb, 13, true, IndexedColors.BLACK);
            kpiAlert = font(wb, 13, true, IndexedColors.RED);

            header = wb.createCellStyle();
            Font hf = wb.createFont();
            hf.setBold(true);
            hf.setColor(IndexedColors.WHITE.getIndex());
            header.setFont(hf);
            header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setWrapText(true);
            border(header);

            text = cellStyle(wb, null, false);
            integer = cellStyle(wb, fmt.getFormat("#,##0"), false);
            amount = cellStyle(wb, fmt.getFormat("#,##0.00"), false);
            pct = cellStyle(wb, fmt.getFormat("0.00%"), false);
            date = cellStyle(wb, fmt.getFormat("dd-mmm-yyyy"), false);
            textAlert = cellStyle(wb, null, true);
            intAlert = cellStyle(wb, fmt.getFormat("#,##0"), true);
            amountAlert = cellStyle(wb, fmt.getFormat("#,##0.00"), true);
            pctAlert = cellStyle(wb, fmt.getFormat("0.00%"), true);
            dateAlert = cellStyle(wb, fmt.getFormat("dd-mmm-yyyy"), true);
        }

        private static CellStyle font(Workbook wb, int size, boolean bold, IndexedColors color) {
            CellStyle s = wb.createCellStyle();
            Font f = wb.createFont();
            f.setFontHeightInPoints((short) size);
            f.setBold(bold);
            f.setColor(color.getIndex());
            s.setFont(f);
            return s;
        }

        private static CellStyle cellStyle(Workbook wb, Short format, boolean alert) {
            CellStyle s = wb.createCellStyle();
            if (format != null) s.setDataFormat(format);
            if (alert) {
                s.setFillForegroundColor(IndexedColors.ROSE.getIndex());
                s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            border(s);
            return s;
        }

        private static void border(CellStyle s) {
            s.setBorderBottom(BorderStyle.THIN);
            s.setBorderTop(BorderStyle.THIN);
            s.setBorderLeft(BorderStyle.THIN);
            s.setBorderRight(BorderStyle.THIN);
            s.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            s.setTopBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            s.setLeftBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            s.setRightBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        }
    }
}
