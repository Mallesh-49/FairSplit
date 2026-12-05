package com.fairsplit.repository;

import com.fairsplit.domain.GroupBudget;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GroupBudgetRepository extends JpaRepository<GroupBudget, Long> {

    List<GroupBudget> findAllByGroupIdOrderByCurrencyAsc(Long groupId);

    Optional<GroupBudget> findByGroupIdAndCurrency(Long groupId, String currency);
}
