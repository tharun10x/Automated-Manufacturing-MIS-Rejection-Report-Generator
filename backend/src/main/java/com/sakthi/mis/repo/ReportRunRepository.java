package com.sakthi.mis.repo;

import com.sakthi.mis.domain.ReportRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReportRunRepository extends JpaRepository<ReportRun, Long> {
    List<ReportRun> findTop100ByOrderByGeneratedAtDesc();
}
