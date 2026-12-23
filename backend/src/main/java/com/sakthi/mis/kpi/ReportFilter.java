package com.sakthi.mis.kpi;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Period plus optional department / part filters shared by dashboard and reports. */
public record ReportFilter(LocalDate from, LocalDate to, String deptCode, String partNo) {

    /**
     * Longest period a user may ask for: one year (366 days, so a leap year fits). The KPI queries read every
     * shift and inspection row in the period, and the dashboard also reads the period before it, so a very long
     * range would make the server do far more work than any MIS screen or report needs.
     */
    public static final int MAX_REQUEST_DAYS = 366;

    public ReportFilter {
        if (from == null || to == null) throw new IllegalArgumentException("from and to dates are required");
        if (to.isBefore(from)) throw new IllegalArgumentException("'to' date is before 'from' date");
        deptCode = blankToNull(deptCode);
        partNo = blankToNull(partNo);
    }

    /** Filter from a user request (dashboard, preview, generate): the usual checks plus the one-year limit. */
    public static ReportFilter requested(LocalDate from, LocalDate to, String deptCode, String partNo) {
        ReportFilter f = new ReportFilter(from, to, deptCode, partNo);
        if (f.days() > MAX_REQUEST_DAYS)
            throw new IllegalArgumentException("Choose a period of one year or less (at most " + MAX_REQUEST_DAYS
                    + " days). The selected period is " + f.days() + " days.");
        return f;
    }

    /** Number of days in the period, counting both ends. */
    public long days() {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    /** Same-length period immediately before this one (for week-over-week / month-over-month deltas). */
    public ReportFilter previous() {
        long days = days();
        return new ReportFilter(from.minusDays(days), from.minusDays(1), deptCode, partNo);
    }

    public ReportFilter withDept(String code) {
        return new ReportFilter(from, to, code, partNo);
    }

    public ReportFilter withPeriod(LocalDate newFrom, LocalDate newTo) {
        return new ReportFilter(newFrom, newTo, deptCode, partNo);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
