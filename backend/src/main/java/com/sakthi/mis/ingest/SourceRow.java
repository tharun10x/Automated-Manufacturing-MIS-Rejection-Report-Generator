package com.sakthi.mis.ingest;

import java.util.Map;

/** One input row from any source (CSV, Excel, JDBC). Keys are lower-case column names. */
public record SourceRow(int lineNo, Map<String, String> values, String raw) {

    public String get(String column) {
        String v = values.get(column);
        return v == null ? "" : v.trim();
    }
}
