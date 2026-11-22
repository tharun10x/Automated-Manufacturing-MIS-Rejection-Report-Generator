package com.sakthi.mis.report;

import com.sakthi.mis.config.MisProperties;
import com.sakthi.mis.domain.Machine;
import com.sakthi.mis.kpi.KpiModels.*;
import com.sakthi.mis.kpi.KpiQueries;
import com.sakthi.mis.kpi.ReportFilter;
import com.sakthi.mis.report.ReportDocument.Kpi;
import com.sakthi.mis.report.ReportDocument.Section;
import com.sakthi.mis.repo.MachineRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Turns KPIs into the content of each standard report, including the rule-based summary lines
 * that sit at the top of every report.
 */
@Component
@Transactional(readOnly = true)
public class ReportBuilder {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd MMM yyyy");

    private final KpiQueries kpi;
    private final MachineRepository machineRepo;
    private final MisProperties props;

    public ReportBuilder(KpiQueries kpi, MachineRepository machineRepo, MisProperties props) {
        this.kpi = kpi;
        this.machineRepo = machineRepo;
        this.props = props;
    }

    public ReportDocument build(ReportType type, ReportFilter f) {
        return switch (type) {
            case WEEKLY_FOUNDRY -> weekly(type, f.withDept("FDY"), true);
            case WEEKLY_MACHINE_SHOP -> weekly(type, f.withDept("MCS"), false);
            case MONTHLY_REJECTION -> monthlyRejection(f);
        };
    }

    // ================================================================ weekly (foundry / machine shop)

    private ReportDocument weekly(ReportType type, ReportFilter f, boolean foundry) {
        ReportFilter prev = f.previous();
        ProductionTotals prod = kpi.productionTotals(f);
        QualityTotals q = kpi.qualityTotals(f);
        QualityTotals qPrev = kpi.qualityTotals(prev);
        ProductionTotals prodPrev = kpi.productionTotals(prev);
        List<ProductStat> products = kpi.byProduct(f);
        List<DefectStat> pareto = kpi.defectPareto(f);
        double threshold = props.alerts().rejectionThresholdPct();

        List<Kpi> kpis = new ArrayList<>();
        kpis.add(new Kpi("Planned qty", num(prod.planned()), null, false));
        kpis.add(new Kpi("Produced qty", num(prod.produced()), deltaPct(prod.produced(), prodPrev.produced()), false));
        kpis.add(new Kpi("Plan achievement", pct(prod.achievementPct()), null, prod.achievementPct() < 90));
        if (foundry) {
            kpis.add(new Kpi("Metal poured", tonnes(prod.pouredKg()), null, false));
            double yield = prod.pouredKg().signum() == 0 ? 0
                    : q.goodKg().multiply(BigDecimal.valueOf(100)).divide(prod.pouredKg(), 2, RoundingMode.HALF_UP).doubleValue();
            kpis.add(new Kpi("Casting yield", pct(yield), null, false));
        }
        kpis.add(new Kpi("Inspected", num(q.inspected()), null, false));
        kpis.add(new Kpi("Rejected", num(q.rejected()), null, false));
        kpis.add(new Kpi("Rejection % (count)", pct(q.rejectionPct()), deltaPts(q.rejectionPct(), qPrev.rejectionPct(), "prev week"),
                q.rejectionPct() > threshold));
        if (foundry) kpis.add(new Kpi("Rejection % (weight)", pct(q.rejectionPctByWeight()), null, false));
        kpis.add(new Kpi("Rework %", pct(q.reworkPct()), null, false));
        kpis.add(new Kpi("Rejection cost", money(q.cost()), null, false));

        List<String> summary = new ArrayList<>();
        summary.add(String.format("%s rejection %s (%s); plan achievement %s.",
                foundry ? "Foundry" : "Machine shop", pct(q.rejectionPct()),
                deltaPts(q.rejectionPct(), qPrev.rejectionPct(), "previous week"), pct(prod.achievementPct())));
        addDefectAndPartLines(summary, pareto, q, products, threshold);

        List<Section> sections = new ArrayList<>();
        sections.add(dailySection(f, foundry));
        sections.add(shiftSection(f));
        if (!foundry) {
            Section machines = machineSection(f);
            sections.add(machines);
            List<String> idle = machines.rows().stream().filter(r -> ((Number) r.get(5)).longValue() == 0)
                    .map(r -> (String) r.get(0)).toList();
            if (!idle.isEmpty()) summary.add("No production entries this week for: " + String.join(", ", idle) + " (idle or missing data).");
        }
        sections.add(productSection(products, threshold, foundry));
        sections.add(paretoSection(pareto, q.rejected()));

        return doc(type.title(), period(f), filters(f), kpis, summary, sections);
    }

    // ================================================================ monthly rejection

    private ReportDocument monthlyRejection(ReportFilter f) {
        LocalDate prevFrom = f.from().minusMonths(1);
        ReportFilter prev = f.withPeriod(prevFrom, f.from().minusDays(1));
        QualityTotals q = kpi.qualityTotals(f);
        QualityTotals qPrev = kpi.qualityTotals(prev);
        List<ProductStat> products = kpi.byProduct(f);
        List<DefectStat> pareto = kpi.defectPareto(f);
        double threshold = props.alerts().rejectionThresholdPct();

        List<Kpi> kpis = List.of(
                new Kpi("Inspected", num(q.inspected()), null, false),
                new Kpi("Rejected", num(q.rejected()), deltaPct(q.rejected(), qPrev.rejected()), false),
                new Kpi("Rejection %", pct(q.rejectionPct()), deltaPts(q.rejectionPct(), qPrev.rejectionPct(), "prev month"),
                        q.rejectionPct() > threshold),
                new Kpi("Rejection PPM", num(q.ppm()), null, false),
                new Kpi("Rejected weight", tonnes(q.rejectedKg()), null, false),
                new Kpi("Rework %", pct(q.reworkPct()), null, false),
                new Kpi("Cost of rejection", money(q.cost()), deltaPct(q.cost().doubleValue(), qPrev.cost().doubleValue()), false));

        List<String> summary = new ArrayList<>();
        summary.add(String.format("Rejection %s for the month (%s); cost of rejection %s.",
                pct(q.rejectionPct()), deltaPts(q.rejectionPct(), qPrev.rejectionPct(), "previous month"), money(q.cost())));
        addDefectAndPartLines(summary, pareto, q, products, threshold);
        List<String> repeat = repeatOffenders(f);
        if (!repeat.isEmpty()) summary.add("Repeat offenders (same defect in 3+ weeks): " + String.join("; ", repeat) + ".");

        List<Section> sections = new ArrayList<>();
        sections.add(groupSection("Department-wise rejection", "Department", kpi.byDepartment(f), threshold));
        sections.add(groupSection("Stage-wise rejection", "Stage", kpi.byStage(f), threshold));
        List<ProductStat> sorted = products.stream()
                .sorted(Comparator.comparingDouble(ProductStat::rejectionPct).reversed()).toList();
        sections.add(productSection(sorted, threshold, false));
        sections.add(paretoSection(pareto, q.rejected()));
        sections.add(defectMatrixSection(f, pareto));
        sections.add(trendSection(f));

        String period = f.from().getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + f.from().getYear()
                + " (" + f.from().format(DMY) + " to " + f.to().format(DMY) + ")";
        return doc(ReportType.MONTHLY_REJECTION.title(), period, filters(f), kpis, summary, sections);
    }

    // ================================================================ sections

    private Section dailySection(ReportFilter f, boolean foundry) {
        List<String> cols = new ArrayList<>(List.of("Date", "Day", "Planned", "Produced", "Ach %"));
        if (foundry) cols.add("Poured (kg)");
        cols.addAll(List.of("Inspected", "Rejected", "Rej %"));
        List<List<Object>> rows = new ArrayList<>();
        for (DailyStat d : kpi.daily(f)) {
            List<Object> r = new ArrayList<>(List.of(d.date(), d.date().getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    d.planned(), d.produced(), KpiPct.of(d.produced(), d.planned())));
            if (foundry) r.add(d.pouredKg());
            r.addAll(List.of(d.inspected(), d.rejected(), d.rejectionPct()));
            rows.add(r);
        }
        return new Section("Day-wise production and rejection", null, cols, rows, List.of());
    }

    private Section shiftSection(ReportFilter f) {
        List<List<Object>> rows = kpi.byShift(f).stream()
                .map(g -> List.<Object>of(g.label(), g.inspected(), g.rejected(), g.reworked(), g.rejectionPct()))
                .toList();
        return new Section("Shift-wise quality", null, List.of("Shift", "Inspected", "Rejected", "Reworked", "Rej %"), rows, List.of());
    }

    private Section machineSection(ReportFilter f) {
        Map<String, MachineStat> stats = kpi.byMachine(f).stream()
                .collect(Collectors.toMap(MachineStat::code, m -> m));
        long days = java.time.temporal.ChronoUnit.DAYS.between(f.from(), f.to()) + 1;
        List<List<Object>> rows = new ArrayList<>();
        List<Integer> alerts = new ArrayList<>();
        List<Machine> machines = machineRepo.findAll().stream()
                .filter(m -> "MCS".equals(m.getDepartment().getCode()))
                .sorted(Comparator.comparing(Machine::getCode)).toList();
        for (Machine m : machines) {
            MachineStat s = stats.get(m.getCode());
            long planned = s == null ? 0 : s.planned();
            long produced = s == null ? 0 : s.produced();
            long run = s == null ? 0 : s.daysRun();
            if (run < days) alerts.add(rows.size());
            rows.add(List.of(m.getCode(), m.getName(), planned, produced, KpiPct.of(produced, planned), run));
        }
        return new Section("Machine-wise output", "Highlighted: machine has no entries on one or more days of the period.",
                List.of("Machine", "Name", "Planned", "Produced", "Ach %", "Days with entries"), rows, alerts);
    }

    private Section productSection(List<ProductStat> products, double threshold, boolean showPoured) {
        List<String> cols = new ArrayList<>(List.of("Part no", "Part name", "Planned", "Produced", "Ach %"));
        if (showPoured) cols.add("Poured (kg)");
        cols.addAll(List.of("Inspected", "Rejected", "Rej %", "Rej kg", "Rej cost"));
        List<List<Object>> rows = new ArrayList<>();
        List<Integer> alerts = new ArrayList<>();
        for (ProductStat p : products) {
            if (p.rejectionPct() > threshold) alerts.add(rows.size());
            List<Object> r = new ArrayList<>(List.of(p.partNo(), p.name(), p.planned(), p.produced(), p.achievementPct()));
            if (showPoured) r.add(p.pouredKg());
            r.addAll(List.of(p.inspected(), p.rejected(), p.rejectionPct(), p.rejectedKg(), p.cost()));
            rows.add(r);
        }
        return new Section("Product-wise summary", "Highlighted: rejection above " + pct(threshold) + ".", cols, rows, alerts);
    }

    private Section paretoSection(List<DefectStat> pareto, long totalRejected) {
        List<List<Object>> rows = new ArrayList<>();
        long cumulative = 0;
        int rank = 1;
        for (DefectStat d : pareto) {
            cumulative += d.rejected();
            rows.add(List.of((long) rank++, d.code(), d.description(), d.category(), d.rejected(),
                    KpiPct.of(d.rejected(), totalRejected), KpiPct.of(cumulative, totalRejected), d.cost()));
        }
        return new Section("Defect Pareto", "Defects causing ~80% of rejections are the ones to attack first.",
                List.of("Rank", "Code", "Defect", "Category", "Rejected", "Share %", "Cumulative %", "Cost"), rows, List.of());
    }

    private Section groupSection(String heading, String label, List<GroupStat> groups, double threshold) {
        List<List<Object>> rows = new ArrayList<>();
        List<Integer> alerts = new ArrayList<>();
        for (GroupStat g : groups) {
            if (g.rejectionPct() > threshold) alerts.add(rows.size());
            rows.add(List.of(g.label(), g.inspected(), g.rejected(), g.reworked(), g.rejectionPct(), g.rejectedKg(), g.cost()));
        }
        return new Section(heading, null, List.of(label, "Inspected", "Rejected", "Reworked", "Rej %", "Rej kg", "Cost"), rows, alerts);
    }

    private Section defectMatrixSection(ReportFilter f, List<DefectStat> pareto) {
        List<String> defects = pareto.stream().limit(8).map(DefectStat::code).toList();
        Map<String, Map<String, Long>> matrix = new TreeMap<>();
        for (DefectProductCell c : kpi.defectByProduct(f)) {
            matrix.computeIfAbsent(c.partNo(), k -> new HashMap<>()).merge(c.defectCode(), c.rejected(), Long::sum);
        }
        List<String> cols = new ArrayList<>();
        cols.add("Part no");
        cols.addAll(defects);
        cols.add("Total");
        List<List<Object>> rows = new ArrayList<>();
        matrix.forEach((part, byDefect) -> {
            List<Object> r = new ArrayList<>();
            r.add(part);
            for (String d : defects) r.add(byDefect.getOrDefault(d, 0L));
            r.add(byDefect.values().stream().mapToLong(Long::longValue).sum());
            rows.add(r);
        });
        return new Section("Defect x product matrix (rejected qty)", "Columns are the top defects by quantity.", cols, rows, List.of());
    }

    private Section trendSection(ReportFilter f) {
        ReportFilter year = f.withPeriod(f.from().minusMonths(11).withDayOfMonth(1), f.to());
        List<List<Object>> rows = kpi.monthly(year).stream()
                .map(m -> List.<Object>of(m.month(), m.inspected(), m.rejected(), m.rejectionPct(), m.cost()))
                .toList();
        return new Section("12-month rejection trend", null, List.of("Month", "Inspected", "Rejected", "Rej %", "Cost"), rows, List.of());
    }

    // ================================================================ summary rules

    private void addDefectAndPartLines(List<String> summary, List<DefectStat> pareto, QualityTotals q,
                                       List<ProductStat> products, double threshold) {
        if (!pareto.isEmpty() && q.rejected() > 0) {
            DefectStat top = pareto.get(0);
            summary.add(String.format("Top defect: %s (%s) with %s pcs, %s of all rejections.",
                    top.description(), top.code(), num(top.rejected()), pct(KpiPct.of(top.rejected(), q.rejected()))));
        }
        products.stream().filter(p -> p.inspected() > 0)
                .max(Comparator.comparingDouble(ProductStat::rejectionPct))
                .ifPresent(p -> summary.add(String.format("Highest rejection: %s %s at %s.", p.partNo(), p.name(), pct(p.rejectionPct()))));
        long above = products.stream().filter(p -> p.rejectionPct() > threshold).count();
        if (above > 0) summary.add(above + " part(s) above the " + pct(threshold) + " rejection threshold (highlighted below).");
        if (q.inspected() == 0) summary.add("No inspection data found for this period. Check that PMS data has been imported.");
    }

    /** Part + defect pairs that show up in 3 or more distinct ISO weeks of the period. */
    private List<String> repeatOffenders(ReportFilter f) {
        Map<String, Set<Integer>> weeks = new HashMap<>();
        for (LocalDate start = f.from(); !start.isAfter(f.to()); start = start.plusDays(7)) {
            LocalDate end = start.plusDays(6).isAfter(f.to()) ? f.to() : start.plusDays(6);
            int week = start.getDayOfYear() / 7;
            for (DefectProductCell c : kpi.defectByProduct(f.withPeriod(start, end))) {
                weeks.computeIfAbsent(c.partNo() + " / " + c.defectCode(), k -> new HashSet<>()).add(week);
            }
        }
        return weeks.entrySet().stream().filter(e -> e.getValue().size() >= 3)
                .map(Map.Entry::getKey).sorted().limit(5).toList();
    }

    // ================================================================ formatting helpers

    private ReportDocument doc(String title, String period, String filters, List<Kpi> kpis,
                               List<String> summary, List<Section> sections) {
        return new ReportDocument(props.companyName(), props.plantName(), title, period, filters,
                kpis, summary, sections, null, null, null, null, LocalDateTime.now());
    }

    private static String period(ReportFilter f) {
        return f.from().format(DMY) + " to " + f.to().format(DMY);
    }

    private static String filters(ReportFilter f) {
        List<String> parts = new ArrayList<>();
        parts.add("Department: " + (f.deptCode() == null ? "All" : f.deptCode()));
        parts.add("Part: " + (f.partNo() == null ? "All" : f.partNo()));
        return String.join("  |  ", parts);
    }

    static String num(long v) {
        return String.format(Locale.ENGLISH, "%,d", v);
    }

    static String pct(double v) {
        return String.format(Locale.ENGLISH, "%.2f%%", v);
    }

    static String money(BigDecimal v) {
        return String.format(Locale.ENGLISH, "Rs %,.0f", v);
    }

    static String tonnes(BigDecimal kg) {
        return String.format(Locale.ENGLISH, "%,.2f t", kg.doubleValue() / 1000.0);
    }

    static String deltaPts(double now, double before, String label) {
        if (before == 0) return "no data for " + label;
        double d = Math.round((now - before) * 100) / 100.0;
        return String.format(Locale.ENGLISH, "%s%.2f pts vs %s", d >= 0 ? "+" : "", d, label);
    }

    static String deltaPct(double now, double before) {
        if (before == 0) return null;
        double d = (now - before) * 100.0 / before;
        return String.format(Locale.ENGLISH, "%s%.1f%% vs prev", d >= 0 ? "+" : "", d);
    }

    /** Percent helper usable from table rows (returns a Double so writers format it as a percentage). */
    static final class KpiPct {
        static Double of(long part, long whole) {
            return whole == 0 ? 0.0 : Math.round(part * 10000.0 / whole) / 100.0;
        }
    }
}
