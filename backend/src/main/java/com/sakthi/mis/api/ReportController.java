package com.sakthi.mis.api;

import com.sakthi.mis.domain.ReportRun;
import com.sakthi.mis.kpi.ReportFilter;
import com.sakthi.mis.report.ReportDocument;
import com.sakthi.mis.report.ReportService;
import com.sakthi.mis.report.ReportType;
import com.sakthi.mis.security.CurrentUser;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final CurrentUser currentUser;

    public ReportController(ReportService reportService, CurrentUser currentUser) {
        this.reportService = reportService;
        this.currentUser = currentUser;
    }

    public record ReportTypeInfo(String type, String title, String fixedDept, LocalDate defaultFrom, LocalDate defaultTo) {}

    /** Report types with the period an officer most likely wants pre-filled. */
    @GetMapping("/types")
    public List<ReportTypeInfo> types() {
        LocalDate today = LocalDate.now();
        return Arrays.stream(ReportType.values()).map(t -> {
            ReportFilter f = ReportService.defaultPeriod(t, today);
            return new ReportTypeInfo(t.name(), t.title(), t.fixedDept(), f.from(), f.to());
        }).toList();
    }

    @GetMapping("/{type}/preview")
    public ReportDocument preview(@PathVariable ReportType type,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(required = false) String dept,
                                  @RequestParam(required = false) String part) {
        return reportService.preview(type, ReportFilter.requested(from, to, dept, part));
    }

    /** Generate now. Without from/to the default period (last week / last month) is used. */
    @PostMapping("/{type}/generate")
    public ReportRun generate(@PathVariable ReportType type,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                              @RequestParam(required = false) String dept,
                              @RequestParam(required = false) String part) {
        ReportFilter def = ReportService.defaultPeriod(type, LocalDate.now());
        ReportFilter f = ReportFilter.requested(from != null ? from : def.from(), to != null ? to : def.to(), dept, part);
        return reportService.generate(type, f, "MANUAL", currentUser.signature());
    }

    @GetMapping("/runs")
    public List<ReportRun> runs() {
        return reportService.recent();
    }

    @GetMapping("/runs/{id}")
    public ReportRun run(@PathVariable Long id) {
        return reportService.get(id);
    }

    /** approve=true approves as the signed-in user; the approver name is never taken from the request. */
    public record SignOffRequest(String remarks, boolean approve) {}

    /** Save remarks and/or approve a DRAFT run. Files are rebuilt so the downloaded PDF shows the sign-off. */
    @PutMapping("/runs/{id}/sign-off")
    public ReportRun signOff(@PathVariable Long id, @RequestBody SignOffRequest req) {
        return reportService.signOff(id, req.remarks(), req.approve() ? currentUser.signature() : null);
    }

    @GetMapping("/runs/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id, @RequestParam(defaultValue = "pdf") String format) {
        ReportRun run = reportService.get(id);
        Path path = reportService.file(run, format);
        boolean pdf = "pdf".equalsIgnoreCase(format);
        MediaType type = pdf ? MediaType.APPLICATION_PDF
                : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(path.getFileName().toString()).build().toString())
                .body(new FileSystemResource(path));
    }

    @ExceptionHandler(org.springframework.beans.TypeMismatchException.class)
    public ResponseEntity<Map<String, String>> badType() {
        return ResponseEntity.badRequest().body(Map.of("error",
                "Unknown report type. Use one of: " + Arrays.toString(ReportType.values())));
    }
}
