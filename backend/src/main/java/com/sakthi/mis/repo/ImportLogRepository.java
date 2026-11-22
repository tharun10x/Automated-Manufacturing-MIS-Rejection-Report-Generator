package com.sakthi.mis.repo;

import com.sakthi.mis.domain.ImportLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ImportLogRepository extends JpaRepository<ImportLog, Long> {
    List<ImportLog> findTop50ByOrderByStartedAtDesc();
}
