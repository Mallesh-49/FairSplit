package com.fairsplit.repository;

import com.fairsplit.domain.RecurringExpenseSplit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RecurringExpenseSplitRepository extends JpaRepository<RecurringExpenseSplit, Long> {

    List<RecurringExpenseSplit> findAllByRecurringExpenseIdOrderByUserIdAsc(Long recurringExpenseId);
}
