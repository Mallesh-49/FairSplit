package com.fairsplit.repository;

import com.fairsplit.domain.ExpenseSplit;
import com.fairsplit.domain.ExpenseSplitId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExpenseSplitRepository extends JpaRepository<ExpenseSplit, ExpenseSplitId> {

    List<ExpenseSplit> findAllByGroupId(Long groupId);

    List<ExpenseSplit> findAllById_ExpenseId(Long expenseId);

    List<ExpenseSplit> findAllByGroupIdAndId_UserId(Long groupId, Long userId);
}
