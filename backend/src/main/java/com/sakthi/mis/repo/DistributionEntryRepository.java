package com.sakthi.mis.repo;

import com.sakthi.mis.domain.DistributionEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DistributionEntryRepository extends JpaRepository<DistributionEntry, Long> {
    List<DistributionEntry> findByReportTypeAndActiveTrue(String reportType);
}
