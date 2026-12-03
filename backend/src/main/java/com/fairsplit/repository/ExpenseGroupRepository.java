package com.fairsplit.repository;

import com.fairsplit.domain.ExpenseGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExpenseGroupRepository extends JpaRepository<ExpenseGroup, Long> {

    List<ExpenseGroup> findAllByCreatedByUserId(Long userId);
}
