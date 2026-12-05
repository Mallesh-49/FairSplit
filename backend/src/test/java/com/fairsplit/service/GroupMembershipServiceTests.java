package com.fairsplit.service;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.User;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class GroupMembershipServiceTests {

    @Autowired
    private GroupMembershipService groupMembershipService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private ExpenseService expenseService;

    @Autowired
    private SettlementService settlementService;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void onlyOwnerCanAssignAdminRoleAndOwnerRoleCannotBeAssigned() {
        User owner = saveUser("owner@example.test");
        User admin = saveUser("admin@example.test");
        User member = saveUser("member@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), admin.getId(), GroupRole.ADMIN);
        addMember(group.getId(), member.getId(), GroupRole.MEMBER);

        assertThrows(AccessDeniedException.class, () -> groupMembershipService.updateMemberRole(
                admin.getId(), group.getId(), member.getId(), GroupRole.ADMIN
        ));
        assertEquals(GroupRole.ADMIN, groupMembershipService.updateMemberRole(
                owner.getId(), group.getId(), member.getId(), GroupRole.ADMIN
        ).getRole());
        assertEquals(GroupRole.MEMBER, groupMembershipService.updateMemberRole(
                owner.getId(), group.getId(), member.getId(), GroupRole.MEMBER
        ).getRole());
        assertThrows(IllegalArgumentException.class, () -> groupMembershipService.updateMemberRole(
                owner.getId(), group.getId(), member.getId(), GroupRole.OWNER
        ));
    }

    @Test
    void ownersAndAdminsCanRemoveRegularMembersButNotAdminsOrOwners() {
        User owner = saveUser("owner@example.test");
        User admin = saveUser("admin@example.test");
        User member = saveUser("member@example.test");
        User anotherAdmin = saveUser("another-admin@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), admin.getId(), GroupRole.ADMIN);
        addMember(group.getId(), member.getId(), GroupRole.MEMBER);
        addMember(group.getId(), anotherAdmin.getId(), GroupRole.ADMIN);

        groupMembershipService.removeMember(admin.getId(), group.getId(), member.getId());

        assertEquals(MembershipStatus.LEFT, findMember(group.getId(), member.getId()).getStatus());
        assertThrows(AccessDeniedException.class, () -> groupMembershipService.removeMember(
                admin.getId(), group.getId(), anotherAdmin.getId()
        ));
        assertThrows(AccessDeniedException.class, () -> groupMembershipService.removeMember(
                owner.getId(), group.getId(), owner.getId()
        ));
    }

    @Test
    void blocksLeavingUntilPendingSettlementsAreResolved() {
        User owner = saveUser("owner@example.test");
        User member = saveUser("member@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), member.getId(), GroupRole.MEMBER);
        var pendingSettlement = settlementService.recordSettlement(
                owner.getId(),
                new CreateSettlementCommand(
                        group.getId(),
                        member.getId(),
                        owner.getId(),
                        new BigDecimal("5.00"),
                        "USD",
                        null
                )
        );

        assertThrows(IllegalStateException.class, () -> groupMembershipService.leaveGroup(
                member.getId(), group.getId()
        ));
        settlementService.cancelSettlement(member.getId(), group.getId(), pendingSettlement.getId());
        groupMembershipService.leaveGroup(member.getId(), group.getId());

        assertEquals(MembershipStatus.LEFT, findMember(group.getId(), member.getId()).getStatus());
    }

    @Test
    void blocksRemovalUntilOutstandingBalancesAreSettled() {
        User owner = saveUser("owner@example.test");
        User member = saveUser("member@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), member.getId(), GroupRole.MEMBER);
        expenseService.createExpense(owner.getId(), new CreateExpenseCommand(
                group.getId(),
                owner.getId(),
                "Dinner",
                "Food",
                new BigDecimal("10.00"),
                "USD",
                ExpenseSplitType.EQUAL,
                LocalDate.of(2026, 12, 4),
                List.of(
                        new ExpenseParticipantInput(owner.getId(), null, null),
                        new ExpenseParticipantInput(member.getId(), null, null)
                )
        ));

        assertThrows(IllegalStateException.class, () -> groupMembershipService.removeMember(
                owner.getId(), group.getId(), member.getId()
        ));
        var settlement = settlementService.recordSettlement(
                member.getId(),
                new CreateSettlementCommand(
                        group.getId(),
                        member.getId(),
                        owner.getId(),
                        new BigDecimal("5.00"),
                        "USD",
                        null
                )
        );
        settlementService.completeSettlement(member.getId(), group.getId(), settlement.getId());
        groupMembershipService.removeMember(owner.getId(), group.getId(), member.getId());

        assertEquals(MembershipStatus.LEFT, findMember(group.getId(), member.getId()).getStatus());
    }

    @Test
    void ownerCannotLeaveWithoutOwnershipTransfer() {
        User owner = saveUser("owner@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);

        assertThrows(IllegalStateException.class, () -> groupMembershipService.leaveGroup(
                owner.getId(), group.getId()
        ));
        assertEquals(MembershipStatus.ACTIVE, findMember(group.getId(), owner.getId()).getStatus());
    }

    @Test
    void transferPromotesActiveMemberAndDemotesPreviousOwnerToAdmin() {
        User owner = saveUser("owner@example.test");
        User nextOwner = saveUser("next-owner@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), nextOwner.getId(), GroupRole.MEMBER);

        GroupMember transferred = groupMembershipService.transferOwnership(
                owner.getId(),
                group.getId(),
                nextOwner.getId()
        );

        assertEquals(GroupRole.OWNER, transferred.getRole());
        assertEquals(GroupRole.ADMIN, findMember(group.getId(), owner.getId()).getRole());
        assertEquals(MembershipStatus.ACTIVE, findMember(group.getId(), owner.getId()).getStatus());
        assertEquals(GroupRole.OWNER, findMember(group.getId(), nextOwner.getId()).getRole());

        groupMembershipService.leaveGroup(owner.getId(), group.getId());
        assertEquals(MembershipStatus.LEFT, findMember(group.getId(), owner.getId()).getStatus());
    }

    @Test
    void onlyOwnerCanTransferAndTargetMustBeAnotherActiveMember() {
        User owner = saveUser("owner@example.test");
        User admin = saveUser("admin@example.test");
        User member = saveUser("member@example.test");
        User outsider = saveUser("outsider@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), admin.getId(), GroupRole.ADMIN);
        addMember(group.getId(), member.getId(), GroupRole.MEMBER);

        assertThrows(AccessDeniedException.class, () -> groupMembershipService.transferOwnership(
                admin.getId(),
                group.getId(),
                member.getId()
        ));
        assertThrows(IllegalArgumentException.class, () -> groupMembershipService.transferOwnership(
                owner.getId(),
                group.getId(),
                owner.getId()
        ));
        assertThrows(EntityNotFoundException.class, () -> groupMembershipService.transferOwnership(
                owner.getId(),
                group.getId(),
                outsider.getId()
        ));
        assertEquals(GroupRole.OWNER, findMember(group.getId(), owner.getId()).getRole());
        assertEquals(GroupRole.MEMBER, findMember(group.getId(), member.getId()).getRole());
    }

    private User saveUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("x".repeat(60));
        user.setDisplayName("Test user");
        return userRepository.save(user);
    }

    private void addMember(Long groupId, Long userId, GroupRole role) {
        GroupMember member = new GroupMember();
        member.setId(new GroupMemberId(groupId, userId));
        member.setRole(role);
        member.setStatus(MembershipStatus.ACTIVE);
        groupMemberRepository.save(member);
    }

    private GroupMember findMember(Long groupId, Long userId) {
        return groupMemberRepository.findById(new GroupMemberId(groupId, userId)).orElseThrow();
    }
}
