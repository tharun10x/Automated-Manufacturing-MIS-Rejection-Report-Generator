package com.sakthi.mis.ingest;

import com.sakthi.mis.domain.ImportLog;
import com.sakthi.mis.repo.InspectionEntryRepository;
import com.sakthi.mis.repo.ProductionEntryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.ResultSetMetaData;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pulls production and inspection rows straight from the PMS database (read-only view) on a schedule.
 * The two queries must return the same column names as the CSV import and take one parameter: the
 * earliest date to fetch. Rows already loaded are skipped, so overlapping pulls are safe.
 *
 * Enable with mis.pms.jdbc.enabled=true and point url/queries at the real PMS.
 */
@Component
@ConditionalOnProperty(name = "mis.pms.jdbc.enabled", havingValue = "true")
public class PmsJdbcConnector {

    private static final Logger log = LoggerFactory.getLogger(PmsJdbcConnector.class);

    private final JdbcTemplate pms;
    private final ImportService importService;
    private final ProductionEntryRepository productionRepo;
    private final InspectionEntryRepository inspectionRepo;
    private final String productionQuery;
    private final String inspectionQuery;
    private final int lookbackDays;

    public PmsJdbcConnector(ImportService importService,
                            ProductionEntryRepository productionRepo,
                            InspectionEntryRepository inspectionRepo,
                            @Value("${mis.pms.jdbc.url}") String url,
                            @Value("${mis.pms.jdbc.username:}") String username,
                            @Value("${mis.pms.jdbc.password:}") String password,
                            @Value("${mis.pms.jdbc.production-query}") String productionQuery,
                            @Value("${mis.pms.jdbc.inspection-query}") String inspectionQuery,
                            @Value("${mis.pms.jdbc.lookback-days:3}") int lookbackDays) {
        this.pms = new JdbcTemplate(new DriverManagerDataSource(url, username, password));
        this.importService = importService;
        this.productionRepo = productionRepo;
        this.inspectionRepo = inspectionRepo;
        this.productionQuery = productionQuery;
        this.inspectionQuery = inspectionQuery;
        this.lookbackDays = lookbackDays;
    }

    @Scheduled(cron = "${mis.pms.jdbc.cron:0 30 6 * * *}", zone = "${mis.schedule.zone:Asia/Kolkata}")
    public void pull() {
        LocalDate prodSince = since(productionRepo.findLatestDate());
        LocalDate inspSince = since(inspectionRepo.findLatestDate());
        ImportLog p = importService.importProduction("pms-jdbc-production", "JDBC", fetch(productionQuery, prodSince));
        ImportLog i = importService.importInspection("pms-jdbc-inspection", "JDBC", fetch(inspectionQuery, inspSince));
        log.info("PMS pull done: production {} rows loaded, inspection {} rows loaded", p.getLoadedRows(), i.getLoadedRows());
    }

    private LocalDate since(LocalDate latest) {
        return latest == null ? LocalDate.now().minusDays(90) : latest.minusDays(lookbackDays);
    }

    private List<SourceRow> fetch(String sql, LocalDate since) {
        int[] line = {1};
        return pms.query(sql, (rs, n) -> {
            ResultSetMetaData md = rs.getMetaData();
            Map<String, String> values = new HashMap<>();
            StringBuilder raw = new StringBuilder();
            for (int c = 1; c <= md.getColumnCount(); c++) {
                Object v = rs.getObject(c);
                String s = v == null ? "" : v.toString();
                values.put(TabularReader.normalise(md.getColumnLabel(c)), s);
                if (c > 1) raw.append(',');
                raw.append(s);
            }
            return new SourceRow(++line[0], values, raw.toString());
        }, java.sql.Date.valueOf(since));
    }
}
