package com.fairsplit.repository;

import com.fairsplit.domain.GroupActivity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GroupActivityRepository extends JpaRepository<GroupActivity, Long> {

    List<GroupActivity> findTop100ByGroupIdOrderByCreatedAtDescIdDesc(Long groupId);
}
