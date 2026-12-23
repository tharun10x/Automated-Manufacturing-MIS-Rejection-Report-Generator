package com.sakthi.mis.report;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Format-neutral report content. Builders fill it from KPIs; Excel and PDF writers render it.
 * Changing a report layout means changing a builder (content) or a writer (styling), never both.
 */
public record ReportDocument(
        String company,
        String plant,
        String title,
        String period,
        String filters,
        List<Kpi> kpis,
        List<String> summary,
        List<Section> sections,
        String remarks,
        String preparedBy,
        String approvedBy,
        LocalDateTime approvedAt,
        LocalDateTime generatedAt) {

    /** A headline number. {@code delta} is optional text such as "+1.2 pts vs prev week". */
    public record Kpi(String label, String value, String delta, boolean alert) {}

    /**
     * A table. Cells hold String, Long, Integer, Double (percent, 2 dp), BigDecimal (amount) or LocalDate.
     * {@code alertRows} are row indexes to highlight (e.g. rejection above threshold).
     */
    public record Section(String heading, String note, List<String> columns, List<List<Object>> rows,
                          List<Integer> alertRows) {}

    /** SHA-256 over the figures (not the sign-off or timestamps): equal hashes mean the approver saw these numbers. */
    public String contentHash() {
        String content = String.valueOf(java.util.Arrays.asList(title, period, filters, kpis, summary, sections));
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public ReportDocument withSignOff(String remarks, String preparedBy, String approvedBy, LocalDateTime approvedAt) {
        return new ReportDocument(company, plant, title, period, filters, kpis, summary, sections,
                remarks, preparedBy, approvedBy, approvedAt, generatedAt);
    }
}
