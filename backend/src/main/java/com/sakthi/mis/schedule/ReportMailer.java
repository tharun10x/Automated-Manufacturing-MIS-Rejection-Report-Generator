package com.sakthi.mis.schedule;

import com.sakthi.mis.config.MisProperties;
import com.sakthi.mis.domain.DistributionEntry;
import com.sakthi.mis.domain.ReportRun;
import com.sakthi.mis.report.ReportService;
import com.sakthi.mis.report.ReportType;
import com.sakthi.mis.repo.DistributionEntryRepository;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.util.List;

/** Emails a generated report (PDF + Excel attached) to the report's distribution list. */
@Component
public class ReportMailer {

    private static final Logger log = LoggerFactory.getLogger(ReportMailer.class);

    private final JavaMailSender mailSender;
    private final DistributionEntryRepository distributionRepo;
    private final ReportService reportService;
    private final MisProperties props;

    public ReportMailer(JavaMailSender mailSender, DistributionEntryRepository distributionRepo,
                        ReportService reportService, MisProperties props) {
        this.mailSender = mailSender;
        this.distributionRepo = distributionRepo;
        this.reportService = reportService;
        this.props = props;
    }

    /** @return true when mail was sent */
    public boolean send(ReportRun run) {
        if (!props.mail().enabled()) {
            log.info("Mail disabled (mis.mail.enabled=false); run {} archived only", run.getId());
            return false;
        }
        if (!"DRAFT".equals(run.getStatus()) && !"APPROVED".equals(run.getStatus())) return false;
        List<String> to = distributionRepo.findByReportTypeAndActiveTrue(run.getReportType()).stream()
                .map(DistributionEntry::getEmail).toList();
        if (to.isEmpty()) {
            log.info("No recipients configured for {}", run.getReportType());
            return false;
        }
        try {
            ReportType type = ReportType.valueOf(run.getReportType());
            MimeMessage msg = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
            helper.setFrom(props.mail().from());
            helper.setTo(to.toArray(String[]::new));
            helper.setSubject(type.title() + " | " + run.getPeriodFrom() + " to " + run.getPeriodTo());
            helper.setText("""
                    Dear Sir/Madam,

                    Please find attached the %s for %s to %s.

                    Highlights:
                    %s

                    This report was generated automatically by the MIS report generator.
                    """.formatted(type.title(), run.getPeriodFrom(), run.getPeriodTo(),
                    run.getSummary() == null ? "-" : "- " + run.getSummary().replace("\n", "\n- ")));
            helper.addAttachment(run.getPdfFile(), new FileSystemResource(reportService.file(run, "pdf")));
            helper.addAttachment(run.getExcelFile(), new FileSystemResource(reportService.file(run, "excel")));
            mailSender.send(msg);
            reportService.markEmailed(run);
            log.info("Mailed run {} to {}", run.getId(), to);
            return true;
        } catch (Exception e) {
            log.error("Mailing run {} failed", run.getId(), e);
            return false;
        }
    }
}
