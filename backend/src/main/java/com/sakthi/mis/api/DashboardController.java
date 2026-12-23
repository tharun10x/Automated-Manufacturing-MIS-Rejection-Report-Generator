package com.sakthi.mis.api;

import com.sakthi.mis.kpi.DashboardService;
import com.sakthi.mis.kpi.ReportFilter;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public DashboardService.Dashboard dashboard(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String dept,
            @RequestParam(required = false) String part) {
        return dashboardService.dashboard(ReportFilter.requested(from, to, dept, part));
    }

    @GetMapping("/data/freshness")
    public DashboardService.Freshness freshness() {
        return dashboardService.freshness();
    }
}
