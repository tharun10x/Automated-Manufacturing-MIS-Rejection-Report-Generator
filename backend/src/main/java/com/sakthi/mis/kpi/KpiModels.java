package com.sakthi.mis.kpi;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;

/** KPI value objects. Percentages are computed here so every screen and report uses one definition. */
public final class KpiModels {

    private KpiModels() {}

    static double pct(double part, double whole) {
        return whole == 0 ? 0 : Math.round(part * 10000.0 / whole) / 100.0;
    }

    public record ProductionTotals(long planned, long produced, BigDecimal pouredKg) {
        /** Plan achievement % = produced / planned. */
        @JsonProperty("achievementPct") public double achievementPct() { return pct(produced, planned); }
    }

    public record QualityTotals(long inspected, long accepted, long rejected, long reworked,
                                BigDecimal rejectedKg, BigDecimal goodKg, BigDecimal cost) {
        /** Rejection % (by count) = rejected / inspected. */
        @JsonProperty("rejectionPct") public double rejectionPct() { return pct(rejected, inspected); }
        @JsonProperty("reworkPct") public double reworkPct() { return pct(reworked, inspected); }
        /** Rejection % (by weight) = rejected kg / (rejected kg + good kg). */
        @JsonProperty("rejectionPctByWeight") public double rejectionPctByWeight() {
            double r = rejectedKg.doubleValue();
            return pct(r, r + goodKg.doubleValue());
        }
        /** Parts per million rejected. */
        @JsonProperty("ppm") public long ppm() { return inspected == 0 ? 0 : Math.round(rejected * 1_000_000.0 / inspected); }
    }

    public record DefectStat(String code, String description, String category,
                             long rejected, BigDecimal weightKg, BigDecimal cost) {}

    public record ProductStat(String partNo, String name, long planned, long produced, BigDecimal pouredKg,
                              long inspected, long rejected, long reworked, BigDecimal rejectedKg, BigDecimal cost) {
        @JsonProperty("rejectionPct") public double rejectionPct() { return pct(rejected, inspected); }
        @JsonProperty("achievementPct") public double achievementPct() { return pct(produced, planned); }
    }

    public record MachineStat(String code, String name, long planned, long produced, long daysRun) {
        @JsonProperty("achievementPct") public double achievementPct() { return pct(produced, planned); }
    }

    public record DailyStat(LocalDate date, long planned, long produced, BigDecimal pouredKg,
                            long inspected, long rejected) {
        @JsonProperty("rejectionPct") public double rejectionPct() { return pct(rejected, inspected); }
    }

    public record GroupStat(String label, long inspected, long rejected, long reworked, BigDecimal rejectedKg, BigDecimal cost) {
        @JsonProperty("rejectionPct") public double rejectionPct() { return pct(rejected, inspected); }
    }

    public record MonthStat(String month, long inspected, long rejected, BigDecimal cost) {
        @JsonProperty("rejectionPct") public double rejectionPct() { return pct(rejected, inspected); }
    }

    public record DefectProductCell(String partNo, String defectCode, long rejected) {}
}
