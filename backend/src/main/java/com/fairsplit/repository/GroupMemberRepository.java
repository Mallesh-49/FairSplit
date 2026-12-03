package com.fairsplit.repository;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.enums.MembershipStatus;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
