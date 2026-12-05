package com.fairsplit.service;

import com.fairsplit.domain.ExpenseGroup;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.Invitation;
import com.fairsplit.domain.User;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.InvitationStatus;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.InvitationRepository;
import com.fairsplit.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InvitationServiceTests {

    @Autowired
    private InvitationService invitationService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Autowired
    private InvitationRepository invitationRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void createsEmailBoundInvitationWithHashedTokenAndFifteenDayExpiry() throws Exception {
        User owner = createUser("owner@example.test");
        ExpenseGroup group = groupService.createGroup(owner.getId(), "Trip", null);
        LocalDateTime beforeCreation = LocalDateTime.now(Clock.systemUTC());

        CreatedInvitation created = invitationService.createInvitation(
                group.getId(), owner.getId(), "  Invitee@Example.Test "
        );

        LocalDateTime afterCreation = LocalDateTime.now(Clock.systemUTC());
        Invitation stored = invitationRepository.findById(created.id()).orElseThrow();
        byte[] rawToken = Base64.getUrlDecoder().decode(created.token());
        byte[] expectedHash = MessageDigest.getInstance("SHA-256").digest(rawToken);
        assertEquals("invitee@example.test", created.invitedEmail());
        assertEquals("http://localhost:5173/#invite=" + created.token(), created.invitationUrl());
        assertFalse(created.emailSent());
        assertTrue(created.expiresAt().isAfter(beforeCreation.plusDays(15).minusSeconds(1)));
        assertFalse(created.expiresAt().isAfter(afterCreation.plusDays(15).plusSeconds(1)));
        assertArrayEquals(expectedHash, stored.getTokenHash());
        assertFalse(java.util.Arrays.equals(rawToken, stored.getTokenHash()));
        assertEquals(InvitationStatus.PENDING, stored.getStatus());
    }

    @Test
    void onlyActiveOwnersAndAdminsMayManageInvitations() {
        User owner = createUser("owner@example.test");
        User member = createUser("member@example.test");
        ExpenseGroup group = groupService.createGroup(owner.getId(), "Trip", null);
        addMembership(group.getId(), member.getId(), GroupRole.MEMBER, MembershipStatus.ACTIVE);

        assertThrows(
                AccessDeniedException.class,
                () -> invitationService.createInvitation(group.getId(), member.getId(), null)
        );
    }

    @Test
    void acceptsEmailBoundInvitationAndCreatesActiveMembership() {
        User owner = createUser("owner@example.test");
        User invitee = createUser("INVITEE@example.test");
        ExpenseGroup group = groupService.createGroup(owner.getId(), "Trip", null);
        CreatedInvitation created = invitationService.createInvitation(
                group.getId(), owner.getId(), "invitee@example.test"
        );

        InvitationAcceptance result = invitationService.acceptInvitation(created.token(), invitee.getId());

        GroupMember membership = groupMemberRepository.findById(
                new GroupMemberId(group.getId(), invitee.getId())
        ).orElseThrow();
        Invitation invitation = invitationRepository.findById(created.id()).orElseThrow();
        assertEquals(InvitationStatus.ACCEPTED, result.status());
        assertEquals(MembershipStatus.ACTIVE, membership.getStatus());
        assertEquals(GroupRole.MEMBER, membership.getRole());
        assertEquals(invitee.getId(), invitation.getAcceptedByUserId());
        assertEquals(InvitationStatus.ACCEPTED, invitation.getStatus());
    }

    @Test
    void rejectsEmailMismatchWithoutConsumingInvitation() {
        User owner = createUser("owner@example.test");
        User wrongUser = createUser("wrong@example.test");
        ExpenseGroup group = groupService.createGroup(owner.getId(), "Trip", null);
        CreatedInvitation created = invitationService.createInvitation(
                group.getId(), owner.getId(), "invitee@example.test"
        );

        assertThrows(
                AccessDeniedException.class,
                () -> invitationService.acceptInvitation(created.token(), wrongUser.getId())
        );
        assertEquals(
                InvitationStatus.PENDING,
                invitationRepository.findById(created.id()).orElseThrow().getStatus()
        );
    }

    @Test
    void marksExpiredInvitationWhenAcceptanceIsAttempted() {
        User owner = createUser("owner@example.test");
        User invitee = createUser("invitee@example.test");
        ExpenseGroup group = groupService.createGroup(owner.getId(), "Trip", null);
        CreatedInvitation created = invitationService.createInvitation(group.getId(), owner.getId(), null);
        Invitation invitation = invitationRepository.findById(created.id()).orElseThrow();
        invitation.setExpiresAt(LocalDateTime.now(Clock.systemUTC()).minusMinutes(1));
        invitationRepository.save(invitation);

        InvitationAcceptance result = invitationService.acceptInvitation(created.token(), invitee.getId());

        assertEquals(InvitationStatus.EXPIRED, result.status());
        assertEquals(
                InvitationStatus.EXPIRED,
                invitationRepository.findById(created.id()).orElseThrow().getStatus()
        );
        assertFalse(groupMemberRepository.existsById_GroupIdAndId_UserId(group.getId(), invitee.getId()));
    }

    @Test
    void reactivatesFormerMemberAsRegularMemberForOpenInvitation() {
        User owner = createUser("owner@example.test");
        User formerMember = createUser("former@example.test");
        ExpenseGroup group = groupService.createGroup(owner.getId(), "Trip", null);
        addMembership(group.getId(), formerMember.getId(), GroupRole.ADMIN, MembershipStatus.LEFT);
        CreatedInvitation created = invitationService.createInvitation(group.getId(), owner.getId(), null);

        invitationService.acceptInvitation(created.token(), formerMember.getId());

        GroupMember membership = groupMemberRepository.findById(
                new GroupMemberId(group.getId(), formerMember.getId())
        ).orElseThrow();
        assertEquals(MembershipStatus.ACTIVE, membership.getStatus());
        assertEquals(GroupRole.MEMBER, membership.getRole());
    }

    @Test
    void revokesPendingInvitationAndDoesNotExposeTokenInSummary() {
        User owner = createUser("owner@example.test");
        ExpenseGroup group = groupService.createGroup(owner.getId(), "Trip", null);
        CreatedInvitation created = invitationService.createInvitation(group.getId(), owner.getId(), null);

        InvitationSummary result = invitationService.revokeInvitation(
                group.getId(), created.id(), owner.getId()
        );

        assertEquals(InvitationStatus.REVOKED, result.status());
        assertEquals(
                InvitationStatus.REVOKED,
                invitationRepository.findById(created.id()).orElseThrow().getStatus()
        );
    }

    private User createUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("x".repeat(60));
        user.setDisplayName("Test user");
        return userRepository.save(user);
    }

    private void addMembership(
            Long groupId,
            Long userId,
            GroupRole role,
            MembershipStatus status
    ) {
        GroupMember membership = new GroupMember();
        membership.setId(new GroupMemberId(groupId, userId));
        membership.setRole(role);
        membership.setStatus(status);
        groupMemberRepository.save(membership);
    }
}
