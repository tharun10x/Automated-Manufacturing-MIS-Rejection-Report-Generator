package com.sakthi.mis.kpi;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Period plus optional department / part filters shared by dashboard and reports. */
public record ReportFilter(LocalDate from, LocalDate to, String deptCode, String partNo) {

    public ReportFilter {
        if (from == null || to == null) throw new IllegalArgumentException("from and to dates are required");
        if (to.isBefore(from)) throw new IllegalArgumentException("'to' date is before 'from' date");
        deptCode = blankToNull(deptCode);
        partNo = blankToNull(partNo);
    }

    /** Same-length period immediately before this one (for week-over-week / month-over-month deltas). */
    public ReportFilter previous() {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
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
