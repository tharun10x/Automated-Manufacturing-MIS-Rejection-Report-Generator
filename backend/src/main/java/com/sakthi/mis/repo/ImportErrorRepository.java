package com.sakthi.mis.repo;

import com.sakthi.mis.domain.ImportError;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ImportErrorRepository extends JpaRepository<ImportError, Long> {
    List<ImportError> findByImportIdOrderByLineNo(Long importId);
}
