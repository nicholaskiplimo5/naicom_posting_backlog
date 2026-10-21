package com.turnkey.naicombacklog.repository;

import com.turnkey.naicombacklog.model.BacklogFailureLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Repository
public interface BacklogFailureLogRepository extends JpaRepository<BacklogFailureLog, Long> {

    /** A single DELETE statement, rather than the select-then-delete-each a derived delete runs. */
    @Modifying
    @Transactional
    @Query("DELETE FROM BacklogFailureLog f WHERE f.policyBatchNumber = :policyBatchNumber")
    int deleteByPolicyBatchNumber(@Param("policyBatchNumber") BigDecimal policyBatchNumber);
}
