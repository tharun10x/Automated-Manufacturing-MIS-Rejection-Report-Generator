package com.sakthi.mis.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "distribution_list")
public class DistributionEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "report_type")
    private String reportType;
    private String email;
    private boolean active = true;

    public Long getId() { return id; }
    public String getReportType() { return reportType; }
    public void setReportType(String reportType) { this.reportType = reportType; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
