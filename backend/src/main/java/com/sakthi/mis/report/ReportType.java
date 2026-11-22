package com.sakthi.mis.report;

public enum ReportType {
    WEEKLY_FOUNDRY("Weekly Foundry Report", "FDY"),
    WEEKLY_MACHINE_SHOP("Weekly Machine Shop Report", "MCS"),
    MONTHLY_REJECTION("Monthly Rejection Report", null);

    private final String title;
    private final String fixedDept;

    ReportType(String title, String fixedDept) {
        this.title = title;
        this.fixedDept = fixedDept;
    }

    public String title() { return title; }

    /** Department the report is locked to, or null when the user may filter freely. */
    public String fixedDept() { return fixedDept; }
}
