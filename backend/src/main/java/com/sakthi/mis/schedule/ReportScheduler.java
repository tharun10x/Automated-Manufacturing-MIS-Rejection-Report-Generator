package com.sakthi.mis.schedule;

import com.sakthi.mis.domain.ReportRun;
import com.sakthi.mis.report.ReportService;
import com.sakthi.mis.report.ReportType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Generates the standard reports on schedule: weekly Foundry + Machine Shop for the previous Mon-Sun,
 * monthly rejection for the previous month. Each run is archived and, if mail is enabled, emailed.
 */
@Component
@ConditionalOnProperty(name = "mis.schedule.enabled", havingValue = "true", matchIfMissing = true)
public class ReportScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReportScheduler.class);

    private final ReportService reportService;
    private final ReportMailer mailer;
    private final ZoneId zone;

    public ReportScheduler(ReportService reportService, ReportMailer mailer,
                           com.sakthi.mis.config.MisProperties props) {
        this.reportService = reportService;
        this.mailer = mailer;
        this.zone = ZoneId.of(props.schedule().zone());
    }

    @Scheduled(cron = "${mis.schedule.weekly-cron}", zone = "${mis.schedule.zone}")
    public void weekly() {
        run(List.of(ReportType.WEEKLY_FOUNDRY, ReportType.WEEKLY_MACHINE_SHOP));
    }

    @Scheduled(cron = "${mis.schedule.monthly-cron}", zone = "${mis.schedule.zone}")
    public void monthly() {
        run(List.of(ReportType.MONTHLY_REJECTION));
    }

    /** Also used by the "run schedule now" button so the demo does not wait for Monday. */
    public List<ReportRun> run(List<ReportType> types) {
        LocalDate today = LocalDate.now(zone);
        return types.stream().map(type -> {
            ReportRun r = reportService.generate(type, ReportService.defaultPeriod(type, today), "SCHEDULED", "system");
            log.info("Scheduled {} -> run {} ({})", type, r.getId(), r.getStatus());
            mailer.send(r);
            return r;
        }).toList();
    }
}
