package com.sakthi.mis.kpi;

import com.sakthi.mis.domain.Department;
import com.sakthi.mis.kpi.KpiModels.*;
import com.sakthi.mis.repo.DepartmentRepository;
import com.sakthi.mis.repo.ImportLogRepository;
import com.sakthi.mis.repo.InspectionEntryRepository;
import com.sakthi.mis.repo.ProductionEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private static final List<String> SHIFTS = List.of("A", "B", "C");

    private final KpiQueries kpi;
    private final ProductionEntryRepository productionRepo;
    private final InspectionEntryRepository inspectionRepo;
    private final ImportLogRepository importLogRepo;
    private final DepartmentRepository departmentRepo;

    public DashboardService(KpiQueries kpi, ProductionEntryRepository productionRepo,
                            InspectionEntryRepository inspectionRepo, ImportLogRepository importLogRepo,
                            DepartmentRepository departmentRepo) {
        this.kpi = kpi;
        this.productionRepo = productionRepo;
        this.inspectionRepo = inspectionRepo;
        this.importLogRepo = importLogRepo;
        this.departmentRepo = departmentRepo;
    }

    public record Dashboard(ReportFilter filter, ProductionTotals production, QualityTotals quality,
                            QualityTotals previousQuality, ProductionTotals previousProduction,
                            List<DailyStat> daily, List<DefectStat> pareto, List<ProductStat> products,
                            List<MachineStat> machines) {}

    public Dashboard dashboard(ReportFilter f) {
        ReportFilter prev = f.previous();
        return new Dashboard(f, kpi.productionTotals(f), kpi.qualityTotals(f), kpi.qualityTotals(prev),
                kpi.productionTotals(prev), kpi.daily(f), kpi.defectPareto(f), kpi.byProduct(f), kpi.byMachine(f));
    }

    public record MissingShift(LocalDate date, String shift, String deptCode) {}

    public record Freshness(LocalDate latestProductionDate, LocalDate latestInspectionDate,
                            LocalDateTime lastImportAt, List<MissingShift> missingShifts) {}

    /** Latest loaded dates plus production shifts with no entries in the 7 days up to the latest date. */
    public Freshness freshness() {
        LocalDate latestProd = productionRepo.findLatestDate();
        LocalDate latestInsp = inspectionRepo.findLatestDate();
        LocalDateTime lastImport = importLogRepo.findTop50ByOrderByStartedAtDesc().stream()
                .findFirst().map(l -> l.getStartedAt()).orElse(null);
        List<MissingShift> missing = new ArrayList<>();
        if (latestProd != null) {
            LocalDate from = latestProd.minusDays(6);
            Set<String> present = new HashSet<>(productionRepo.findShiftKeys(from, latestProd));
            // A day with no entries at all is treated as a plant holiday, not as missing data.
            Set<String> workingDays = new HashSet<>();
            present.forEach(k -> workingDays.add(k.substring(0, k.indexOf('|'))));
            for (Department d : departmentRepo.findAll()) {
                for (LocalDate day = from; !day.isAfter(latestProd); day = day.plusDays(1)) {
                    if (!workingDays.contains(day.toString())) continue;
                    for (String shift : SHIFTS) {
                        if (!present.contains(day + "|" + shift + "|" + d.getCode())) {
                            missing.add(new MissingShift(day, shift, d.getCode()));
                        }
                    }
                }
            }
        }
        return new Freshness(latestProd, latestInsp, lastImport, missing);
    }
}
