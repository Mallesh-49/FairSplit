package com.fairsplit.repository;

import com.fairsplit.domain.Expense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    List<Expense> findAllByGroupIdAndDeletedAtIsNullOrderByExpenseDateDescIdDesc(Long groupId);

    Optional<Expense> findByIdAndGroupIdAndDeletedAtIsNull(Long id, Long groupId);
}
