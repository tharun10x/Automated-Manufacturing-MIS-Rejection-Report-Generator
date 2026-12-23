package com.sakthi.mis.repo;

import com.sakthi.mis.domain.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsername(String username);
    boolean existsByUsername(String username);
    List<AppUser> findAllByOrderByUsername();
    long countByRoleAndActiveTrue(com.sakthi.mis.security.Role role);
}
