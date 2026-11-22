package com.sakthi.mis.repo;

import com.sakthi.mis.domain.InspectionEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface InspectionEntryRepository extends JpaRepository<InspectionEntry, Long> {

    @Query("""
            select concat(cast(i.entryDate as String), '|', i.shift, '|', d.code, '|', pr.partNo, '|', i.stage, '|', coalesce(i.workOrder, ''), '|', coalesce(dc.code, ''))
            from InspectionEntry i join i.department d join i.product pr left join i.defectCode dc
            where i.entryDate between :from and :to
            """)
    List<String> findKeys(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select max(i.entryDate) from InspectionEntry i")
    LocalDate findLatestDate();
}
