package com.sakthi.mis.report;

import com.sakthi.mis.config.MisProperties;
import com.sakthi.mis.domain.ReportRun;
import com.sakthi.mis.kpi.ReportFilter;
import com.sakthi.mis.repo.ReportRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;

/**
 * Generates, archives, re-generates (with remarks) and approves reports.
 * Every run produces both the Excel and the PDF file and is stored in report_run.
 */
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final ReportBuilder builder;
    private final ExcelReportWriter excelWriter;
    private final PdfReportWriter pdfWriter;
    private final ReportRunRepository runRepo;
    private final Path storage;

    public ReportService(ReportBuilder builder, ExcelReportWriter excelWriter, PdfReportWriter pdfWriter,
                         ReportRunRepository runRepo, MisProperties props) throws IOException {
        this.builder = builder;
        this.excelWriter = excelWriter;
        this.pdfWriter = pdfWriter;
        this.runRepo = runRepo;
        this.storage = Path.of(props.storageDir()).toAbsolutePath().normalize();
        Files.createDirectories(storage);
    }

    /** Default period an officer most likely wants: last full week (Mon-Sun) or last full month. */
    public static ReportFilter defaultPeriod(ReportType type, LocalDate today) {
        if (type == ReportType.MONTHLY_REJECTION) {
            LocalDate first = today.minusMonths(1).withDayOfMonth(1);
            return new ReportFilter(first, first.with(TemporalAdjusters.lastDayOfMonth()), null, null);
        }
        LocalDate lastMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
        return new ReportFilter(lastMonday, lastMonday.plusDays(6), null, null);
    }

    public ReportDocument preview(ReportType type, ReportFilter filter) {
        return builder.build(type, filter);
    }

    public ReportRun generate(ReportType type, ReportFilter filter, String trigger, String user) {
        ReportRun run = new ReportRun();
        run.setReportType(type.name());
        run.setPeriodFrom(filter.from());
        run.setPeriodTo(filter.to());
        run.setDepartmentCode(type.fixedDept() != null ? type.fixedDept() : filter.deptCode());
        run.setPartNo(filter.partNo());
        run.setTriggerType(trigger);
        run.setGeneratedBy(user);
        run.setGeneratedAt(LocalDateTime.now());
        run.setStatus("DRAFT");
        try {
            ReportDocument doc = builder.build(type, filter).withSignOff(null, user, null, null);
            writeFiles(run, doc);
            run.setSummary(String.join("\n", doc.summary()));
            run.setContentHash(doc.contentHash());
        } catch (Exception e) {
            log.error("Report generation failed for {} {}..{}", type, filter.from(), filter.to(), e);
            run.setStatus("FAILED");
            run.setMessage(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return runRepo.save(run);
    }

    /**
     * Approver adds remarks and/or approves; files are rebuilt so the PDF carries the sign-off.
     * Only DRAFT runs can be changed: an APPROVED run is final and a FAILED run cannot be approved.
     * If the underlying data changed since the draft was generated, approval is refused so the approver
     * never signs figures they did not review; the report has to be regenerated first.
     */
    @Transactional
    public ReportRun signOff(Long runId, String remarks, String approvedBy) {
        ReportRun run = runRepo.findByIdForUpdate(runId)
                .orElseThrow(() -> new IllegalArgumentException("Report run " + runId + " not found"));
        if (!"DRAFT".equals(run.getStatus())) {
            throw new ConflictException("Report run " + runId + " is " + run.getStatus()
                    + "; only DRAFT reports can be edited or approved. Generate a new report instead.");
        }
        ReportType type = ReportType.valueOf(run.getReportType());
        ReportFilter filter = new ReportFilter(run.getPeriodFrom(), run.getPeriodTo(),
                type.fixedDept() != null ? null : run.getDepartmentCode(), run.getPartNo());
        if (remarks != null) run.setRemarks(remarks);
        try {
            ReportDocument fresh = builder.build(type, filter);
            if (approvedBy != null && !approvedBy.isBlank()) {
                if (!fresh.contentHash().equals(run.getContentHash())) {
                    throw new ConflictException("PMS data for this period changed after the draft was generated. "
                            + "Generate the report again and review the new figures before approving.");
                }
                run.setApprovedBy(approvedBy);
                run.setApprovedAt(LocalDateTime.now());
                run.setStatus("APPROVED");
            }
            ReportDocument doc = fresh.withSignOff(run.getRemarks(), run.getGeneratedBy(), run.getApprovedBy(), run.getApprovedAt());
            writeFiles(run, doc);
        } catch (IOException e) {
            throw new IllegalStateException("Could not rebuild report files: " + e.getMessage(), e);
        }
        return runRepo.save(run);
    }

    public ReportRun get(Long id) {
        return runRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("Report run " + id + " not found"));
    }

    public List<ReportRun> recent() {
        return runRepo.findTop100ByOrderByGeneratedAtDesc();
    }

    public Path file(ReportRun run, String format) {
        String name = "pdf".equalsIgnoreCase(format) ? run.getPdfFile() : run.getExcelFile();
        if (name == null) throw new IllegalArgumentException("No " + format + " file for run " + run.getId());
        return inStorage(name);
    }

    /** Resolves a report file name and refuses anything that is not a direct child of the storage directory. */
    private Path inStorage(String name) {
        Path p = storage.resolve(name).normalize();
        if (!storage.equals(p.getParent())) throw new IllegalArgumentException("Invalid report file name");
        return p;
    }

    /** Department / part codes become part of the file name: keep only safe characters. */
    private static String safeToken(String s) {
        return s.replaceAll("[^A-Za-z0-9-]", "_");
    }

    public ReportRun markEmailed(ReportRun run) {
        run.setEmailed(true);
        return runRepo.save(run);
    }

    private void writeFiles(ReportRun run, ReportDocument doc) throws IOException {
        String base = run.getReportType().toLowerCase(Locale.ROOT) + "_" + run.getPeriodFrom() + "_" + run.getPeriodTo()
                + (run.getDepartmentCode() != null && ReportType.valueOf(run.getReportType()).fixedDept() == null ? "_" + safeToken(run.getDepartmentCode()) : "")
                + (run.getPartNo() != null ? "_" + safeToken(run.getPartNo()) : "")
                + "_" + LocalDateTime.now().format(FILE_STAMP);
        String xlsx = base + ".xlsx";
        String pdf = base + ".pdf";
        try (OutputStream out = Files.newOutputStream(inStorage(xlsx))) {
            excelWriter.write(doc, out);
        }
        try (OutputStream out = Files.newOutputStream(inStorage(pdf))) {
            pdfWriter.write(doc, out);
        }
        run.setExcelFile(xlsx);
        run.setPdfFile(pdf);
    }
}
