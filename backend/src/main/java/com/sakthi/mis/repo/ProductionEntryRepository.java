package com.sakthi.mis.repo;

import com.sakthi.mis.domain.ProductionEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ProductionEntryRepository extends JpaRepository<ProductionEntry, Long> {

    /** Natural keys already loaded in a date range, used to skip duplicate rows on re-import. */
    @Query("""
            select concat(cast(p.entryDate as String), '|', p.shift, '|', d.code, '|', pr.partNo, '|', coalesce(m.code, ''), '|', p.workOrder)
            from ProductionEntry p join p.department d join p.product pr left join p.machine m
            where p.entryDate between :from and :to
            """)
    List<String> findKeys(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select max(p.entryDate) from ProductionEntry p")
    LocalDate findLatestDate();

    /** date|shift|deptCode combinations that have at least one entry. */
    @Query("""
            select distinct concat(cast(p.entryDate as String), '|', p.shift, '|', p.department.code)
            from ProductionEntry p where p.entryDate between :from and :to
            """)
    List<String> findShiftKeys(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
