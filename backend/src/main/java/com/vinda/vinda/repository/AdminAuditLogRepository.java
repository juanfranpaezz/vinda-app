package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.AdminAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface AdminAuditLogRepository extends JpaRepository<AdminAuditLog, Long> {

    /**
     * Returns all audit log entries, newest first, with admin user details.
     */
    @Query("SELECT a FROM AdminAuditLog a LEFT JOIN FETCH a.adminUser ORDER BY a.createdAt DESC")
    Page<AdminAuditLog> findAllWithAdminUser(Pageable pageable);
}
