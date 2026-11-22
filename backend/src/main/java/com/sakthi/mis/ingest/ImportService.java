package com.sakthi.mis.ingest;

import com.sakthi.mis.domain.*;
import com.sakthi.mis.repo.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Validates PMS rows and loads them into the reporting model.
 * Bad rows are logged with a reason (never silently dropped); rows already loaded are skipped as duplicates,
 * so the same export can be re-uploaded safely.
 */
@Service
public class ImportService {

    private static final Logger log = LoggerFactory.getLogger(ImportService.class);

    public static final List<String> PRODUCTION_COLUMNS = List.of(
            "date", "shift", "dept_code", "part_no", "machine_code", "work_order",
            "planned_qty", "produced_qty", "poured_weight_kg");
    public static final List<String> INSPECTION_COLUMNS = List.of(
            "date", "shift", "dept_code", "part_no", "stage", "work_order", "inspected_qty", "accepted_qty",
            "rejected_qty", "reworked_qty", "defect_code", "rejected_weight_kg");

    private static final Set<String> SHIFTS = Set.of("A", "B", "C");
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("dd.MM.yyyy"));

    private final MasterData masterData;
    private final ProductionEntryRepository productionRepo;
    private final InspectionEntryRepository inspectionRepo;
    private final ImportLogRepository importLogRepo;
    private final ImportErrorRepository importErrorRepo;

    public ImportService(MasterData masterData, ProductionEntryRepository productionRepo,
                         InspectionEntryRepository inspectionRepo, ImportLogRepository importLogRepo,
                         ImportErrorRepository importErrorRepo) {
        this.masterData = masterData;
        this.productionRepo = productionRepo;
        this.inspectionRepo = inspectionRepo;
        this.importLogRepo = importLogRepo;
        this.importErrorRepo = importErrorRepo;
    }

    // ------------------------------------------------------------------ production

    @Transactional
    public ImportLog importProduction(String fileName, String source, List<SourceRow> rows) {
        ImportLog importLog = start("PRODUCTION", fileName, source, rows.size());
        List<ImportError> errors = new ArrayList<>();
        if (!checkColumns(rows, PRODUCTION_COLUMNS, List.of("machine_code", "poured_weight_kg"), importLog, errors)) {
            return finish(importLog, 0, 0, errors);
        }
        MasterData.Snapshot md = masterData.snapshot();

        List<ProductionEntry> valid = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (SourceRow row : rows) {
            try {
                ProductionEntry e = new ProductionEntry();
                e.setEntryDate(parseDate(row.get("date")));
                e.setShift(parseShift(row.get("shift")));
                Department dept = lookup(md.departments(), row.get("dept_code"), "department");
                e.setDepartment(dept);
                e.setProduct(lookup(md.products(), row.get("part_no"), "part"));
                String machineCode = row.get("machine_code");
                if (!machineCode.isEmpty()) {
                    Machine m = lookup(md.machines(), machineCode, "machine");
                    if (!m.getDepartment().getId().equals(dept.getId())) {
                        throw new RowError("machine " + machineCode + " does not belong to " + dept.getCode());
                    }
                    e.setMachine(m);
                } else if (dept.getType() == DepartmentType.MACHINE_SHOP) {
                    throw new RowError("machine_code is required for machine shop entries");
                }
                e.setWorkOrder(required(row.get("work_order"), "work_order"));
                e.setPlannedQty(nonNegativeInt(row.get("planned_qty"), "planned_qty"));
                e.setProducedQty(nonNegativeInt(row.get("produced_qty"), "produced_qty"));
                String poured = row.get("poured_weight_kg");
                if (!poured.isEmpty()) e.setPouredWeightKg(nonNegativeDecimal(poured, "poured_weight_kg"));
                e.setImportId(importLog.getId());
                valid.add(e);
                keys.add(String.join("|", e.getEntryDate().toString(), e.getShift(), dept.getCode(),
                        e.getProduct().getPartNo(), machineCode.toUpperCase(), e.getWorkOrder()));
            } catch (RowError ex) {
                errors.add(new ImportError(importLog.getId(), row.lineNo(), row.raw(), ex.getMessage()));
            }
        }

        int duplicates = 0;
        List<ProductionEntry> toSave = new ArrayList<>();
        if (!valid.isEmpty()) {
            LocalDate min = valid.stream().map(ProductionEntry::getEntryDate).min(LocalDate::compareTo).orElseThrow();
            LocalDate max = valid.stream().map(ProductionEntry::getEntryDate).max(LocalDate::compareTo).orElseThrow();
            Set<String> existing = new HashSet<>(productionRepo.findKeys(min, max));
            for (int i = 0; i < valid.size(); i++) {
                if (existing.add(keys.get(i))) toSave.add(valid.get(i)); else duplicates++;
            }
            productionRepo.saveAll(toSave);
        }
        return finish(importLog, toSave.size(), duplicates, errors);
    }

    // ------------------------------------------------------------------ inspection

    @Transactional
    public ImportLog importInspection(String fileName, String source, List<SourceRow> rows) {
        ImportLog importLog = start("INSPECTION", fileName, source, rows.size());
        List<ImportError> errors = new ArrayList<>();
        if (!checkColumns(rows, INSPECTION_COLUMNS, List.of("work_order", "defect_code", "rejected_weight_kg"), importLog, errors)) {
            return finish(importLog, 0, 0, errors);
        }
        MasterData.Snapshot md = masterData.snapshot();

        List<InspectionEntry> valid = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (SourceRow row : rows) {
            try {
                InspectionEntry e = new InspectionEntry();
                e.setEntryDate(parseDate(row.get("date")));
                e.setShift(parseShift(row.get("shift")));
                Department dept = lookup(md.departments(), row.get("dept_code"), "department");
                e.setDepartment(dept);
                Product product = lookup(md.products(), row.get("part_no"), "part");
                e.setProduct(product);
                e.setStage(required(row.get("stage"), "stage"));
                String workOrder = row.get("work_order");
                e.setWorkOrder(workOrder.isEmpty() ? null : workOrder);
                e.setInspectedQty(nonNegativeInt(row.get("inspected_qty"), "inspected_qty"));
                e.setAcceptedQty(nonNegativeInt(row.get("accepted_qty"), "accepted_qty"));
                e.setRejectedQty(nonNegativeInt(row.get("rejected_qty"), "rejected_qty"));
                e.setReworkedQty(nonNegativeInt(row.get("reworked_qty"), "reworked_qty"));
                int sum = e.getAcceptedQty() + e.getRejectedQty() + e.getReworkedQty();
                if (sum != e.getInspectedQty()) {
                    throw new RowError("accepted + rejected + reworked (" + sum + ") must equal inspected (" + e.getInspectedQty() + ")");
                }
                String defect = row.get("defect_code");
                if (e.getRejectedQty() > 0 && defect.isEmpty()) {
                    throw new RowError("defect_code is required when rejected_qty > 0");
                }
                if (!defect.isEmpty()) {
                    DefectCode dc = lookup(md.defects(), defect, "defect code");
                    if (dc.getDepartmentType() != dept.getType()) {
                        throw new RowError("defect " + dc.getCode() + " is not valid for " + dept.getName());
                    }
                    e.setDefectCode(dc);
                }
                String weight = row.get("rejected_weight_kg");
                BigDecimal rejectedQty = BigDecimal.valueOf(e.getRejectedQty());
                e.setRejectedWeightKg(weight.isEmpty()
                        ? product.getUnitWeightKg().multiply(rejectedQty).setScale(3, RoundingMode.HALF_UP)
                        : nonNegativeDecimal(weight, "rejected_weight_kg"));
                e.setRejectionCost(product.getUnitCost().multiply(rejectedQty).setScale(2, RoundingMode.HALF_UP));
                e.setImportId(importLog.getId());
                valid.add(e);
                keys.add(String.join("|", e.getEntryDate().toString(), e.getShift(), dept.getCode(),
                        product.getPartNo(), e.getStage(), workOrder, defect.toUpperCase()));
            } catch (RowError ex) {
                errors.add(new ImportError(importLog.getId(), row.lineNo(), row.raw(), ex.getMessage()));
            }
        }

        int duplicates = 0;
        List<InspectionEntry> toSave = new ArrayList<>();
        if (!valid.isEmpty()) {
            LocalDate min = valid.stream().map(InspectionEntry::getEntryDate).min(LocalDate::compareTo).orElseThrow();
            LocalDate max = valid.stream().map(InspectionEntry::getEntryDate).max(LocalDate::compareTo).orElseThrow();
            Set<String> existing = new HashSet<>(inspectionRepo.findKeys(min, max));
            for (int i = 0; i < valid.size(); i++) {
                if (existing.add(keys.get(i))) toSave.add(valid.get(i)); else duplicates++;
            }
            inspectionRepo.saveAll(toSave);
        }
        return finish(importLog, toSave.size(), duplicates, errors);
    }

    // ------------------------------------------------------------------ helpers

    private ImportLog start(String type, String fileName, String source, int total) {
        ImportLog l = new ImportLog();
        l.setImportType(type);
        l.setFileName(fileName == null ? "unnamed" : fileName);
        l.setSource(source);
        l.setStartedAt(LocalDateTime.now());
        l.setTotalRows(total);
        l.setStatus("RUNNING");
        return importLogRepo.save(l);
    }

    private ImportLog finish(ImportLog l, int loaded, int duplicates, List<ImportError> errors) {
        importErrorRepo.saveAll(errors);
        l.setLoadedRows(loaded);
        l.setDuplicateRows(duplicates);
        l.setErrorRows(errors.size());
        l.setFinishedAt(LocalDateTime.now());
        l.setStatus(errors.isEmpty() ? "SUCCESS" : loaded > 0 || duplicates > 0 ? "PARTIAL" : "FAILED");
        log.info("Import {} {} '{}': {} loaded, {} duplicates, {} errors",
                l.getId(), l.getImportType(), l.getFileName(), loaded, duplicates, errors.size());
        return importLogRepo.save(l);
    }

    private boolean checkColumns(List<SourceRow> rows, List<String> expected, List<String> optional,
                                 ImportLog l, List<ImportError> errors) {
        if (rows.isEmpty()) {
            errors.add(new ImportError(l.getId(), 1, null, "File has no data rows"));
            return false;
        }
        Set<String> present = rows.get(0).values().keySet();
        List<String> missing = expected.stream().filter(c -> !optional.contains(c) && !present.contains(c)).toList();
        if (!missing.isEmpty()) {
            errors.add(new ImportError(l.getId(), 1, String.join(",", present),
                    "Missing required columns: " + String.join(", ", missing) + ". Expected: " + String.join(", ", expected)));
            return false;
        }
        return true;
    }

    private static <T> T lookup(Map<String, T> map, String code, String what) {
        if (code.isEmpty()) throw new RowError(what + " is required");
        T value = map.get(code.toUpperCase());
        if (value == null) throw new RowError("unknown " + what + " '" + code + "'");
        return value;
    }

    private static LocalDate parseDate(String s) {
        if (s.isEmpty()) throw new RowError("date is required");
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                LocalDate d = LocalDate.parse(s, f);
                if (d.isAfter(LocalDate.now())) throw new RowError("date " + s + " is in the future");
                return d;
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        throw new RowError("invalid date '" + s + "' (use yyyy-MM-dd or dd-MM-yyyy)");
    }

    private static String parseShift(String s) {
        String shift = s.toUpperCase();
        if (!SHIFTS.contains(shift)) throw new RowError("shift must be A, B or C (got '" + s + "')");
        return shift;
    }

    private static String required(String s, String field) {
        if (s.isEmpty()) throw new RowError(field + " is required");
        return s;
    }

    private static int nonNegativeInt(String s, String field) {
        try {
            int v = (int) Double.parseDouble(required(s, field));
            if (v < 0) throw new RowError(field + " cannot be negative");
            return v;
        } catch (NumberFormatException ex) {
            throw new RowError(field + " is not a number: '" + s + "'");
        }
    }

    private static BigDecimal nonNegativeDecimal(String s, String field) {
        try {
            BigDecimal v = new BigDecimal(s);
            if (v.signum() < 0) throw new RowError(field + " cannot be negative");
            return v;
        } catch (NumberFormatException ex) {
            throw new RowError(field + " is not a number: '" + s + "'");
        }
    }
}
