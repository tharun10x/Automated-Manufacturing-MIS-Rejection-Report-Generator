package com.sakthi.mis;

import com.sakthi.mis.domain.ImportLog;
import com.sakthi.mis.domain.ReportRun;
import com.sakthi.mis.ingest.ImportService;
import com.sakthi.mis.ingest.TabularReader;
import com.sakthi.mis.kpi.KpiModels.QualityTotals;
import com.sakthi.mis.kpi.KpiQueries;
import com.sakthi.mis.kpi.ReportFilter;
import com.sakthi.mis.report.ReportService;
import com.sakthi.mis.report.ReportType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class EndToEndTest {

    @Autowired ImportService importService;
    @Autowired KpiQueries kpi;
    @Autowired ReportService reportService;

    private static final String PRODUCTION = """
            date,shift,dept_code,part_no,machine_code,work_order,planned_qty,produced_qty,poured_weight_kg
            2026-01-05,A,FDY,CB-1101,,WO-1,100,95,2400
            2026-01-05,B,FDY,CB-1107,,WO-2,200,200,560
            2026-01-06,A,MCS,CB-1101,CNC-01,WO-3,80,78,
            2026-01-06,A,MCS,CB-1101,,WO-4,80,78,
            2026-01-06,X,FDY,CB-1101,,WO-5,10,10,100
            """;

    private static final String INSPECTION = """
            date,shift,dept_code,part_no,stage,inspected_qty,accepted_qty,rejected_qty,reworked_qty,defect_code,rejected_weight_kg
            2026-01-05,A,FDY,CB-1101,Final,90,90,0,0,,
            2026-01-05,A,FDY,CB-1101,Final,5,0,5,0,BH,
            2026-01-05,B,FDY,CB-1107,Final,200,180,15,5,SH,
            2026-01-06,A,MCS,CB-1101,Final,78,75,3,0,DD,
            2026-01-06,A,MCS,CB-1101,Final,10,5,3,0,DD,
            """;

    @Test
    void importValidatesAndReportsGenerate() throws Exception {
        ImportLog p = importService.importProduction("p.csv", "UPLOAD", rows(PRODUCTION));
        assertThat(p.getLoadedRows()).isEqualTo(3);
        assertThat(p.getErrorRows()).isEqualTo(2); // MCS row without machine, bad shift

        ImportLog again = importService.importProduction("p.csv", "UPLOAD", rows(PRODUCTION));
        assertThat(again.getLoadedRows()).isZero();
        assertThat(again.getDuplicateRows()).isEqualTo(3);

        ImportLog i = importService.importInspection("i.csv", "UPLOAD", rows(INSPECTION));
        assertThat(i.getLoadedRows()).isEqualTo(4);
        assertThat(i.getErrorRows()).isEqualTo(1); // quantities do not add up

        ReportFilter week = new ReportFilter(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 11), "FDY", null);
        QualityTotals q = kpi.qualityTotals(week);
        assertThat(q.inspected()).isEqualTo(295);
        assertThat(q.rejected()).isEqualTo(20);
        assertThat(q.rejectionPct()).isEqualTo(6.78);

        for (ReportType type : ReportType.values()) {
            ReportFilter f = type == ReportType.MONTHLY_REJECTION
                    ? new ReportFilter(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), null, null)
                    : week;
            ReportRun run = reportService.generate(type, f, "MANUAL", "test");
            assertThat(run.getStatus()).as(type + ": " + run.getMessage()).isEqualTo("DRAFT");
            assertThat(Files.size(reportService.file(run, "pdf"))).isPositive();
            assertThat(Files.size(reportService.file(run, "excel"))).isPositive();

            ReportRun approved = reportService.signOff(run.getId(), "Corrective action: check degassing", "QA Head");
            assertThat(approved.getStatus()).isEqualTo("APPROVED");
        }
    }

    private static java.util.List<com.sakthi.mis.ingest.SourceRow> rows(String csv) throws Exception {
        return TabularReader.read("x.csv", new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    }
}
