package com.fairsplit.repository;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.enums.MembershipStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GroupMemberRepository extends JpaRepository<GroupMember, GroupMemberId> {

    List<GroupMember> findAllById_GroupId(Long groupId);

    List<GroupMember> findAllById_GroupIdAndStatus(Long groupId, MembershipStatus status);

    List<GroupMember> findAllById_UserIdAndStatus(Long userId, MembershipStatus status);

    boolean existsById_GroupIdAndId_UserId(Long groupId, Long userId);

    boolean existsById_GroupIdAndId_UserIdAndStatus(
            Long groupId,
            Long userId,
            MembershipStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select member from GroupMember member where member.id = :id")
    java.util.Optional<GroupMember> findByIdForUpdate(@Param("id") GroupMemberId id);
}
