package com.fairsplit.service;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.Invitation;
import com.fairsplit.domain.User;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.InvitationStatus;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.InvitationRepository;
import com.fairsplit.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

@Service
public class InvitationService {

    private static final int VALIDITY_DAYS = 15;
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final InvitationRepository invitationRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final UserRepository userRepository;
    private final InvitationEmailService invitationEmailService;
    private final GroupActivityService groupActivityService;
    private final String appBaseUrl;

    public InvitationService(
            InvitationRepository invitationRepository,
            GroupMemberRepository groupMemberRepository,
            UserRepository userRepository,
            InvitationEmailService invitationEmailService,
            GroupActivityService groupActivityService,
            @Value("${fairsplit.app.base-url:http://localhost:5173}") String appBaseUrl
    ) {
        this.invitationRepository = invitationRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.userRepository = userRepository;
        this.invitationEmailService = invitationEmailService;
        this.groupActivityService = groupActivityService;
        this.appBaseUrl = appBaseUrl.replaceAll("/+$", "");
    }

    @Transactional
    public CreatedInvitation createInvitation(Long groupId, Long creatorUserId, String invitedEmail) {
        requireInvitationManager(groupId, creatorUserId);
        String normalizedEmail = normalizeEmail(invitedEmail);

        byte[] tokenBytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);

        LocalDateTime expiresAt = now().plusDays(VALIDITY_DAYS);
        Invitation invitation = new Invitation();
        invitation.setGroupId(groupId);
        invitation.setCreatedByUserId(creatorUserId);
        invitation.setInvitedEmail(normalizedEmail);
        invitation.setTokenHash(hashToken(tokenBytes));
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiresAt(expiresAt);

        Invitation saved = invitationRepository.save(invitation);
        String invitationUrl = appBaseUrl + "/#invite=" + token;
        boolean emailSent = invitationEmailService.sendInvitation(
                normalizedEmail,
                invitationUrl,
                expiresAt
        );
        groupActivityService.record(
                groupId,
                creatorUserId,
                GroupActivityType.INVITATION_CREATED,
                "Created a group invitation"
        );
        return new CreatedInvitation(
                saved.getId(),
                saved.getGroupId(),
                saved.getInvitedEmail(),
                token,
                saved.getExpiresAt(),
                invitationUrl,
                emailSent
        );
    }

    @Transactional
    public List<InvitationSummary> listInvitations(Long groupId, Long actorUserId) {
        requireInvitationManager(groupId, actorUserId);
        LocalDateTime currentTime = now();
        List<Invitation> invitations = invitationRepository.findAllByGroupIdOrderByCreatedAtDesc(groupId);
        for (Invitation invitation : invitations) {
            if (invitation.getStatus() == InvitationStatus.PENDING
                    && !invitation.getExpiresAt().isAfter(currentTime)) {
                invitation.setStatus(InvitationStatus.EXPIRED);
            }
        }
        return invitations.stream().map(InvitationService::toSummary).toList();
    }

    @Transactional
    public InvitationSummary revokeInvitation(Long groupId, Long invitationId, Long actorUserId) {
        requireInvitationManager(groupId, actorUserId);
        if (invitationId == null) {
            throw new IllegalArgumentException("Invitation ID is required.");
        }
        Invitation invitation = invitationRepository.findByIdAndGroupId(invitationId, groupId)
                .orElseThrow(() -> new EntityNotFoundException("Invitation was not found."));
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new IllegalStateException("Only pending invitations may be revoked.");
        }

        if (!invitation.getExpiresAt().isAfter(now())) {
            invitation.setStatus(InvitationStatus.EXPIRED);
        } else {
            invitation.setStatus(InvitationStatus.REVOKED);
            groupActivityService.record(
                    groupId,
                    actorUserId,
                    GroupActivityType.INVITATION_REVOKED,
                    "Revoked a group invitation"
            );
        }
        return toSummary(invitation);
    }

    @Transactional
    public InvitationAcceptance acceptInvitation(String token, Long acceptingUserId) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Invitation token is required.");
        }
        if (acceptingUserId == null) {
            throw new IllegalArgumentException("Accepting user ID is required.");
        }

        User acceptingUser = userRepository.findById(acceptingUserId)
                .orElseThrow(() -> new EntityNotFoundException("User was not found."));
        byte[] tokenBytes = decodeToken(token);
        Invitation invitation = invitationRepository.findByTokenHash(hashToken(tokenBytes))
                .orElseThrow(() -> new EntityNotFoundException("Invitation was not found."));
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new IllegalStateException("Invitation is no longer pending.");
        }

        LocalDateTime currentTime = now();
        if (!invitation.getExpiresAt().isAfter(currentTime)) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            return new InvitationAcceptance(
                    invitation.getId(),
                    invitation.getGroupId(),
                    InvitationStatus.EXPIRED,
                    null
            );
        }
        if (invitation.getInvitedEmail() != null
                && !invitation.getInvitedEmail().equalsIgnoreCase(acceptingUser.getEmail())) {
            throw new AccessDeniedException("This invitation is for a different email address.");
        }

        GroupMemberId membershipId = new GroupMemberId(invitation.getGroupId(), acceptingUserId);
        GroupMember membership = groupMemberRepository.findById(membershipId).orElseGet(() -> {
            GroupMember newMembership = new GroupMember();
            newMembership.setId(membershipId);
            newMembership.setRole(GroupRole.MEMBER);
            return newMembership;
        });
        if (membership.getStatus() == MembershipStatus.LEFT) {
            membership.setRole(GroupRole.MEMBER);
        }
        membership.setStatus(MembershipStatus.ACTIVE);
        groupMemberRepository.save(membership);

        invitation.setAcceptedByUserId(acceptingUserId);
        invitation.setAcceptedAt(currentTime);
        invitation.setStatus(InvitationStatus.ACCEPTED);
        groupActivityService.record(
                invitation.getGroupId(),
                acceptingUserId,
                GroupActivityType.INVITATION_ACCEPTED,
                "Joined the group using an invitation"
        );
        return new InvitationAcceptance(
                invitation.getId(),
                invitation.getGroupId(),
                invitation.getStatus(),
                invitation.getAcceptedAt()
        );
    }

    private GroupMember requireInvitationManager(Long groupId, Long userId) {
        if (groupId == null || userId == null) {
            throw new AccessDeniedException("Active owner or admin membership is required.");
        }
        GroupMember membership = groupMemberRepository
                .findById(new GroupMemberId(groupId, userId))
                .orElseThrow(() -> new AccessDeniedException(
                        "Active owner or admin membership is required."
                ));
        if (membership.getStatus() != MembershipStatus.ACTIVE
                || (membership.getRole() != GroupRole.OWNER && membership.getRole() != GroupRole.ADMIN)) {
            throw new AccessDeniedException("Active owner or admin membership is required.");
        }
        return membership;
    }

    private static String normalizeEmail(String email) {
        if (email == null) {
            return null;
        }
        String normalized = email.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Invited email must not be blank.");
        }
        if (normalized.length() > 254 || normalized.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Invited email must be a valid address of at most 254 characters.");
        }
        int atIndex = normalized.indexOf('@');
        if (atIndex <= 0 || atIndex != normalized.lastIndexOf('@')
                || atIndex == normalized.length() - 1
                || normalized.indexOf('.', atIndex) < 0) {
            throw new IllegalArgumentException("Invited email must be a valid email address.");
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    private static byte[] decodeToken(String token) {
        try {
            byte[] tokenBytes = Base64.getUrlDecoder().decode(token);
            if (tokenBytes.length != TOKEN_BYTES) {
                throw new IllegalArgumentException("Invitation token is invalid.");
            }
            return tokenBytes;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invitation token is invalid.", exception);
        }
    }

    private static byte[] hashToken(byte[] tokenBytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(tokenBytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(Clock.systemUTC());
    }

    private static InvitationSummary toSummary(Invitation invitation) {
        return new InvitationSummary(
                invitation.getId(),
                invitation.getGroupId(),
                invitation.getInvitedEmail(),
                invitation.getStatus(),
                invitation.getExpiresAt(),
                invitation.getCreatedAt()
        );
    }
}
