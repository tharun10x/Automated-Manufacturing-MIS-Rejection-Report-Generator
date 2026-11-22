package com.sakthi.mis.kpi;

import com.sakthi.mis.kpi.KpiModels.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * All aggregate queries behind the dashboard and the reports. JPQL only, so it runs on H2 and PostgreSQL.
 */
@Repository
@Transactional(readOnly = true)
public class KpiQueries {

    private final EntityManager em;

    public KpiQueries(EntityManager em) {
        this.em = em;
    }

    // ---------------------------------------------------------------- totals

    public ProductionTotals productionTotals(ReportFilter f) {
        Object[] r = single("select sum(e.plannedQty), sum(e.producedQty), sum(e.pouredWeightKg)",
                "ProductionEntry", f);
        return new ProductionTotals(l(r[0]), l(r[1]), d(r[2]));
    }

    public QualityTotals qualityTotals(ReportFilter f) {
        Object[] r = single("""
                select sum(e.inspectedQty), sum(e.acceptedQty), sum(e.rejectedQty), sum(e.reworkedQty),
                       sum(e.rejectedWeightKg), sum((e.acceptedQty + e.reworkedQty) * e.product.unitWeightKg),
                       sum(e.rejectionCost)""", "InspectionEntry", f);
        return new QualityTotals(l(r[0]), l(r[1]), l(r[2]), l(r[3]), d(r[4]), d(r[5]), d(r[6]));
    }

    // ---------------------------------------------------------------- breakdowns

    public List<DefectStat> defectPareto(ReportFilter f) {
        return list("""
                select e.defectCode.code, e.defectCode.description, e.defectCode.category,
                       sum(e.rejectedQty), sum(e.rejectedWeightKg), sum(e.rejectionCost)""",
                "InspectionEntry", f, "e.rejectedQty > 0",
                "group by e.defectCode.code, e.defectCode.description, e.defectCode.category order by sum(e.rejectedQty) desc")
                .stream().map(r -> new DefectStat(s(r[0]), s(r[1]), s(r[2]), l(r[3]), d(r[4]), d(r[5]))).toList();
    }

    public List<ProductStat> byProduct(ReportFilter f) {
        Map<String, Object[]> prod = new LinkedHashMap<>();
        for (Object[] r : list("select e.product.partNo, e.product.name, sum(e.plannedQty), sum(e.producedQty), sum(e.pouredWeightKg)",
                "ProductionEntry", f, null, "group by e.product.partNo, e.product.name")) {
            prod.put(s(r[0]), r);
        }
        Map<String, Object[]> qual = new LinkedHashMap<>();
        for (Object[] r : list("""
                select e.product.partNo, e.product.name, sum(e.inspectedQty), sum(e.rejectedQty), sum(e.reworkedQty),
                       sum(e.rejectedWeightKg), sum(e.rejectionCost)""",
                "InspectionEntry", f, null, "group by e.product.partNo, e.product.name")) {
            qual.put(s(r[0]), r);
        }
        Set<String> parts = new TreeSet<>(prod.keySet());
        parts.addAll(qual.keySet());
        List<ProductStat> out = new ArrayList<>();
        for (String part : parts) {
            Object[] p = prod.get(part);
            Object[] q = qual.get(part);
            String name = p != null ? s(p[1]) : s(q[1]);
            out.add(new ProductStat(part, name,
                    p == null ? 0 : l(p[2]), p == null ? 0 : l(p[3]), p == null ? BigDecimal.ZERO : d(p[4]),
                    q == null ? 0 : l(q[2]), q == null ? 0 : l(q[3]), q == null ? 0 : l(q[4]),
                    q == null ? BigDecimal.ZERO : d(q[5]), q == null ? BigDecimal.ZERO : d(q[6])));
        }
        return out;
    }

    public List<MachineStat> byMachine(ReportFilter f) {
        return list("select e.machine.code, e.machine.name, sum(e.plannedQty), sum(e.producedQty), count(distinct e.entryDate)",
                "ProductionEntry", f, "e.machine is not null", "group by e.machine.code, e.machine.name order by e.machine.code")
                .stream().map(r -> new MachineStat(s(r[0]), s(r[1]), l(r[2]), l(r[3]), l(r[4]))).toList();
    }

    public List<DailyStat> daily(ReportFilter f) {
        Map<LocalDate, Object[]> prod = new TreeMap<>();
        for (Object[] r : list("select e.entryDate, sum(e.plannedQty), sum(e.producedQty), sum(e.pouredWeightKg)",
                "ProductionEntry", f, null, "group by e.entryDate")) {
            prod.put((LocalDate) r[0], r);
        }
        Map<LocalDate, Object[]> qual = new TreeMap<>();
        for (Object[] r : list("select e.entryDate, sum(e.inspectedQty), sum(e.rejectedQty)",
                "InspectionEntry", f, null, "group by e.entryDate")) {
            qual.put((LocalDate) r[0], r);
        }
        List<DailyStat> out = new ArrayList<>();
        for (LocalDate day = f.from(); !day.isAfter(f.to()); day = day.plusDays(1)) {
            Object[] p = prod.get(day);
            Object[] q = qual.get(day);
            out.add(new DailyStat(day,
                    p == null ? 0 : l(p[1]), p == null ? 0 : l(p[2]), p == null ? BigDecimal.ZERO : d(p[3]),
                    q == null ? 0 : l(q[1]), q == null ? 0 : l(q[2])));
        }
        return out;
    }

    public List<GroupStat> byDepartment(ReportFilter f) {
        return group("e.department.name", f);
    }

    public List<GroupStat> byStage(ReportFilter f) {
        return group("e.stage", f);
    }

    public List<GroupStat> byShift(ReportFilter f) {
        return group("e.shift", f);
    }

    /** Month-by-month rejection for the trend chart (aggregated in Java to stay database-neutral). */
    public List<MonthStat> monthly(ReportFilter f) {
        Map<YearMonth, long[]> counts = new TreeMap<>();
        Map<YearMonth, BigDecimal> cost = new TreeMap<>();
        for (Object[] r : list("select e.entryDate, sum(e.inspectedQty), sum(e.rejectedQty), sum(e.rejectionCost)",
                "InspectionEntry", f, null, "group by e.entryDate")) {
            YearMonth ym = YearMonth.from((LocalDate) r[0]);
            long[] c = counts.computeIfAbsent(ym, k -> new long[2]);
            c[0] += l(r[1]);
            c[1] += l(r[2]);
            cost.merge(ym, d(r[3]), BigDecimal::add);
        }
        List<MonthStat> out = new ArrayList<>();
        counts.forEach((ym, c) -> out.add(new MonthStat(ym.toString(), c[0], c[1], cost.get(ym))));
        return out;
    }

    public List<DefectProductCell> defectByProduct(ReportFilter f) {
        return list("select e.product.partNo, e.defectCode.code, sum(e.rejectedQty)",
                "InspectionEntry", f, "e.rejectedQty > 0", "group by e.product.partNo, e.defectCode.code")
                .stream().map(r -> new DefectProductCell(s(r[0]), s(r[1]), l(r[2]))).toList();
    }

    // ---------------------------------------------------------------- plumbing

    private List<GroupStat> group(String expr, ReportFilter f) {
        return list("select " + expr + ", sum(e.inspectedQty), sum(e.rejectedQty), sum(e.reworkedQty), sum(e.rejectedWeightKg), sum(e.rejectionCost)",
                "InspectionEntry", f, null, "group by " + expr + " order by " + expr)
                .stream().map(r -> new GroupStat(s(r[0]), l(r[1]), l(r[2]), l(r[3]), d(r[4]), d(r[5]))).toList();
    }

    private Object[] single(String select, String entity, ReportFilter f) {
        List<Object[]> rows = list(select, entity, f, null, "");
        return rows.isEmpty() ? new Object[10] : rows.get(0);
    }

    private List<Object[]> list(String select, String entity, ReportFilter f, String extraWhere, String tail) {
        StringBuilder jpql = new StringBuilder(select)
                .append(" from ").append(entity).append(" e where e.entryDate between :from and :to");
        if (f.deptCode() != null) jpql.append(" and e.department.code = :dept");
        if (f.partNo() != null) jpql.append(" and e.product.partNo = :part");
        if (extraWhere != null) jpql.append(" and ").append(extraWhere);
        jpql.append(' ').append(tail);
        TypedQuery<Object[]> q = em.createQuery(jpql.toString(), Object[].class)
                .setParameter("from", f.from())
                .setParameter("to", f.to());
        if (f.deptCode() != null) q.setParameter("dept", f.deptCode());
        if (f.partNo() != null) q.setParameter("part", f.partNo());
        return q.getResultList();
    }

    private static long l(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }

    private static BigDecimal d(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal b) return b;
        return new BigDecimal(o.toString());
    }

    private static String s(Object o) {
        return o == null ? "" : o.toString();
    }
}
