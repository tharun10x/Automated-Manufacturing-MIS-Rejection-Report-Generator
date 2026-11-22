package com.sakthi.mis.api;

import com.sakthi.mis.domain.DistributionEntry;
import com.sakthi.mis.domain.ReportRun;
import com.sakthi.mis.report.ReportType;
import com.sakthi.mis.repo.DistributionEntryRepository;
import com.sakthi.mis.schedule.ReportScheduler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/schedule")
public class ScheduleController {

    private final ObjectProvider<ReportScheduler> scheduler;
    private final DistributionEntryRepository distributionRepo;

    public ScheduleController(ObjectProvider<ReportScheduler> scheduler, DistributionEntryRepository distributionRepo) {
        this.scheduler = scheduler;
        this.distributionRepo = distributionRepo;
    }

    /** Runs the scheduled job immediately (demo / catch-up). weekly | monthly */
    @PostMapping("/run-now")
    public List<ReportRun> runNow(@RequestParam(defaultValue = "weekly") String job) {
        ReportScheduler s = scheduler.getIfAvailable();
        if (s == null) throw new IllegalStateException("Scheduler is disabled (mis.schedule.enabled=false)");
        return "monthly".equalsIgnoreCase(job)
                ? s.run(List.of(ReportType.MONTHLY_REJECTION))
                : s.run(List.of(ReportType.WEEKLY_FOUNDRY, ReportType.WEEKLY_MACHINE_SHOP));
    }

    @GetMapping("/recipients")
    public List<DistributionEntry> recipients() {
        return distributionRepo.findAll();
    }

    public record RecipientRequest(String reportType, String email) {}

    @PostMapping("/recipients")
    public DistributionEntry addRecipient(@RequestBody RecipientRequest req) {
        ReportType.valueOf(req.reportType());
        if (req.email() == null || !req.email().contains("@")) throw new IllegalArgumentException("Valid email required");
        DistributionEntry e = new DistributionEntry();
        e.setReportType(req.reportType());
        e.setEmail(req.email().trim());
        return distributionRepo.save(e);
    }

    @DeleteMapping("/recipients/{id}")
    public void removeRecipient(@PathVariable Long id) {
        distributionRepo.deleteById(id);
    }
}
