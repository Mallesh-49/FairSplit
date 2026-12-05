package com.fairsplit.service;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.domain.enums.SettlementStatus;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.SettlementRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupMembershipService {

    private final GroupService groupService;
    private final GroupMemberRepository groupMemberRepository;
    private final SettlementRepository settlementRepository;
    private final BalanceService balanceService;
    private final GroupActivityService groupActivityService;

    public GroupMembershipService(
            GroupService groupService,
            GroupMemberRepository groupMemberRepository,
            SettlementRepository settlementRepository,
            BalanceService balanceService,
            GroupActivityService groupActivityService
    ) {
        this.groupService = groupService;
        this.groupMemberRepository = groupMemberRepository;
        this.settlementRepository = settlementRepository;
        this.balanceService = balanceService;
        this.groupActivityService = groupActivityService;
    }

    @Transactional
    public GroupMember updateMemberRole(Long actorUserId, Long groupId, Long memberUserId, GroupRole role) {
        GroupMember actor = requireActiveMemberForUpdate(actorUserId, groupId, actorUserId);
        if (actor.getRole() != GroupRole.OWNER) {
            throw new AccessDeniedException("Only the group owner may change member roles.");
        }
        if (role == null || role == GroupRole.OWNER) {
            throw new IllegalArgumentException("Only MEMBER and ADMIN roles may be assigned.");
        }

        GroupMember member = requireActiveMemberForUpdate(actorUserId, groupId, memberUserId);
        if (member.getRole() == GroupRole.OWNER) {
            throw new IllegalStateException("Group ownership cannot be changed here.");
        }
        member.setRole(role);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.MEMBER_ROLE_UPDATED,
                "Changed member #" + memberUserId + " role to " + role
        );
        return member;
    }

    @Transactional
    public void removeMember(Long actorUserId, Long groupId, Long memberUserId) {
        GroupMember actor = requireActiveMemberForUpdate(actorUserId, groupId, actorUserId);
        if (actor.getRole() != GroupRole.OWNER && actor.getRole() != GroupRole.ADMIN) {
            throw new AccessDeniedException("Only a group owner or admin may remove members.");
        }

        GroupMember member = requireActiveMemberForUpdate(actorUserId, groupId, memberUserId);
        if (member.getRole() != GroupRole.MEMBER) {
            throw new AccessDeniedException("Only regular members may be removed; demote admins first.");
        }
        requireFinanciallySettled(actorUserId, groupId, memberUserId);
        member.setStatus(MembershipStatus.LEFT);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.MEMBER_REMOVED,
                "Removed member #" + memberUserId
        );
    }

    @Transactional
    public void leaveGroup(Long userId, Long groupId) {
        GroupMember member = requireActiveMemberForUpdate(userId, groupId, userId);
        if (member.getRole() == GroupRole.OWNER) {
            throw new IllegalStateException("Transfer group ownership before leaving.");
        }
        requireFinanciallySettled(userId, groupId, userId);
        member.setStatus(MembershipStatus.LEFT);
        groupActivityService.record(
                groupId,
                userId,
                GroupActivityType.MEMBER_LEFT,
                "Left the group"
        );
    }

    @Transactional
    public GroupMember transferOwnership(Long actorUserId, Long groupId, Long newOwnerUserId) {
        if (newOwnerUserId == null || newOwnerUserId.equals(actorUserId)) {
            throw new IllegalArgumentException("Choose another active group member as the new owner.");
        }
        GroupMember currentOwner = requireActiveMemberForUpdate(actorUserId, groupId, actorUserId);
        if (currentOwner.getRole() != GroupRole.OWNER) {
            throw new AccessDeniedException("Only the current group owner may transfer ownership.");
        }
        GroupMember newOwner = requireActiveMemberForUpdate(actorUserId, groupId, newOwnerUserId);
        if (newOwner.getRole() == GroupRole.OWNER) {
            throw new IllegalStateException("The selected member already owns this group.");
        }
        currentOwner.setRole(GroupRole.ADMIN);
        newOwner.setRole(GroupRole.OWNER);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.OWNERSHIP_TRANSFERRED,
                "Transferred group ownership to member #" + newOwnerUserId
        );
        return newOwner;
    }

    private GroupMember requireActiveMemberForUpdate(Long actorUserId, Long groupId, Long memberUserId) {
        groupService.getGroupForActiveMember(groupId, actorUserId);
        return groupMemberRepository.findByIdForUpdate(new GroupMemberId(groupId, memberUserId))
                .filter(member -> member.getStatus() == MembershipStatus.ACTIVE)
                .orElseThrow(() -> new EntityNotFoundException("Active group member was not found."));
    }

    private void requireFinanciallySettled(Long actorUserId, Long groupId, Long memberUserId) {
        boolean hasOutstandingBalance = balanceService.getBalancesForMember(groupId, actorUserId).stream()
                .filter(balance -> balance.userId().equals(memberUserId))
                .anyMatch(balance -> balance.netBalance().signum() != 0);
        boolean hasPendingSettlement = settlementRepository
                .findAllByGroupIdAndStatusOrderByCreatedAtDesc(groupId, SettlementStatus.PENDING)
                .stream()
                .anyMatch(settlement -> settlement.getFromUserId().equals(memberUserId)
                        || settlement.getToUserId().equals(memberUserId));
        if (hasOutstandingBalance || hasPendingSettlement) {
            throw new IllegalStateException(
                    "Settle all outstanding balances and resolve pending settlements before removing or leaving."
            );
        }
    }
}
