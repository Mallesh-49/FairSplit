package com.fairsplit.service;

import com.fairsplit.domain.ExpenseGroup;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.repository.ExpenseGroupRepository;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
public class GroupService {

    private final ExpenseGroupRepository expenseGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final UserRepository userRepository;
    private final GroupActivityService groupActivityService;

    public GroupService(
            ExpenseGroupRepository expenseGroupRepository,
            GroupMemberRepository groupMemberRepository,
            UserRepository userRepository,
            GroupActivityService groupActivityService
    ) {
        this.expenseGroupRepository = expenseGroupRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.userRepository = userRepository;
        this.groupActivityService = groupActivityService;
    }

    @Transactional
    public ExpenseGroup createGroup(Long creatorUserId, String name, String description) {
        if (creatorUserId == null) {
            throw new IllegalArgumentException("Creator user ID is required.");
        }
        if (!userRepository.existsById(creatorUserId)) {
            throw new EntityNotFoundException("Creator user was not found.");
        }
        if (name == null || name.isBlank() || name.length() > 120) {
            throw new IllegalArgumentException("Group name must contain 1 to 120 characters.");
        }
        if (description != null && description.length() > 500) {
            throw new IllegalArgumentException("Group description must not exceed 500 characters.");
        }

        ExpenseGroup group = new ExpenseGroup();
        group.setName(name);
        group.setDescription(description);
        group.setCreatedByUserId(creatorUserId);
        ExpenseGroup savedGroup = expenseGroupRepository.save(group);

        GroupMember ownerMembership = new GroupMember();
        ownerMembership.setId(new GroupMemberId(savedGroup.getId(), creatorUserId));
        ownerMembership.setRole(GroupRole.OWNER);
        ownerMembership.setStatus(MembershipStatus.ACTIVE);
        groupMemberRepository.save(ownerMembership);
        groupActivityService.record(
                savedGroup.getId(),
                creatorUserId,
                GroupActivityType.GROUP_CREATED,
                "Created group " + name
        );

        return savedGroup;
    }

    @Transactional(readOnly = true)
    public ExpenseGroup getGroupForActiveMember(Long groupId, Long userId) {
        requireActiveMembership(groupId, userId);
        return expenseGroupRepository.findById(groupId)
                .orElseThrow(() -> new EntityNotFoundException("Group was not found."));
    }

    @Transactional(readOnly = true)
    public List<ExpenseGroup> getGroupsForMember(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required.");
        }
        List<Long> groupIds = groupMemberRepository
                .findAllById_UserIdAndStatus(userId, MembershipStatus.ACTIVE)
                .stream()
                .map(membership -> membership.getId().getGroupId())
                .toList();
        return expenseGroupRepository.findAllById(groupIds).stream()
                .sorted(Comparator.comparing(ExpenseGroup::getId))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<GroupMember> getActiveMembersForMember(Long groupId, Long userId) {
        requireActiveMembership(groupId, userId);
        return groupMemberRepository.findAllById_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE);
    }

    private void requireActiveMembership(Long groupId, Long userId) {
        if (groupId == null || userId == null
                || !groupMemberRepository.existsById_GroupIdAndId_UserIdAndStatus(
                        groupId, userId, MembershipStatus.ACTIVE)) {
            throw new AccessDeniedException("Active group membership is required.");
        }
    }
}
