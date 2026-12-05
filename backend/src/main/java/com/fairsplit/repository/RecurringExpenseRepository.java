package com.fairsplit.repository;

import com.fairsplit.domain.RecurringExpense;
import com.fairsplit.domain.enums.RecurringExpenseStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RecurringExpenseRepository extends JpaRepository<RecurringExpense, Long> {

    List<RecurringExpense> findAllByGroupIdAndStatusOrderByNextDueDateAsc(
            Long groupId,
            RecurringExpenseStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select recurringExpense
            from RecurringExpense recurringExpense
            where recurringExpense.id = :id and recurringExpense.groupId = :groupId
            """)
    Optional<RecurringExpense> findByIdAndGroupIdForUpdate(
            @Param("id") Long id,
            @Param("groupId") Long groupId
    );
}
