package com.sakthi.mis.ingest;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Reads CSV or .xlsx exports from PMS into {@link SourceRow}s with normalised (lower-case) headers. */
public final class TabularReader {

    private TabularReader() {}

    public static List<SourceRow> read(String fileName, InputStream in) throws IOException {
        String lower = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xlsx") || lower.endsWith(".xls")) {
            return readExcel(in);
        }
        return readCsv(in);
    }

    private static List<SourceRow> readCsv(InputStream in) throws IOException {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader().setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true).setTrim(true)
                .build();
        List<SourceRow> rows = new ArrayList<>();
        try (CSVParser parser = CSVParser.parse(new InputStreamReader(in, StandardCharsets.UTF_8), format)) {
            List<String> headers = parser.getHeaderNames().stream().map(TabularReader::normalise).toList();
            for (CSVRecord record : parser) {
                Map<String, String> values = new HashMap<>();
                for (int i = 0; i < headers.size() && i < record.size(); i++) {
                    values.put(headers.get(i), record.get(i));
                }
                rows.add(new SourceRow((int) record.getRecordNumber() + 1, values, String.join(",", record.values())));
            }
        }
        return rows;
    }

    private static List<SourceRow> readExcel(InputStream in) throws IOException {
        List<SourceRow> rows = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            Iterator<Row> it = sheet.rowIterator();
            if (!it.hasNext()) return rows;
            Row headerRow = it.next();
            List<String> headers = new ArrayList<>();
            for (Cell c : headerRow) headers.add(normalise(formatter.formatCellValue(c)));
            while (it.hasNext()) {
                Row row = it.next();
                Map<String, String> values = new HashMap<>();
                List<String> raw = new ArrayList<>();
                boolean any = false;
                for (int i = 0; i < headers.size(); i++) {
                    Cell cell = row.getCell(i, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    String v = cellText(cell, formatter);
                    if (!v.isBlank()) any = true;
                    values.put(headers.get(i), v);
                    raw.add(v);
                }
                if (any) rows.add(new SourceRow(row.getRowNum() + 1, values, String.join(",", raw)));
            }
        }
        return rows;
    }

    private static String cellText(Cell cell, DataFormatter formatter) {
        if (cell == null) return "";
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            LocalDate d = cell.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            return d.toString();
        }
        return formatter.formatCellValue(cell).trim();
    }

    static String normalise(String header) {
        return header == null ? "" : header.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
    }
}
