package com.sakthi.mis.repo;

import com.sakthi.mis.domain.ReportRun;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReportRunRepository extends JpaRepository<ReportRun, Long> {
    List<ReportRun> findTop100ByOrderByGeneratedAtDesc();

    /** Row lock so two concurrent sign-offs cannot both approve the same run. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReportRun r where r.id = :id")
    Optional<ReportRun> findByIdForUpdate(@Param("id") Long id);
}
