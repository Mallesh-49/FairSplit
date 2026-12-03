package com.fairsplit.service;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.Settlement;
import com.fairsplit.domain.User;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.domain.enums.SettlementStatus;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SettlementServiceTests {

    @Autowired
    private SettlementService settlementService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Test
    void onlySettlementPartiesCanCompleteAndCompletedSettlementIsTerminal() {
        User sender = saveUser("sender@example.test");
        User recipient = saveUser("recipient@example.test");
        User otherMember = saveUser("other@example.test");
        var group = groupService.createGroup(sender.getId(), "Trip", null);
        addMember(group.getId(), recipient.getId());
        addMember(group.getId(), otherMember.getId());

        Settlement pending = settlementService.recordSettlement(
                otherMember.getId(),
                new CreateSettlementCommand(
                        group.getId(),
                        sender.getId(),
                        recipient.getId(),
                        new BigDecimal("2.50"),
                        "USD",
                        null
                )
        );
        assertEquals(SettlementStatus.PENDING, pending.getStatus());

        assertThrows(
                AccessDeniedException.class,
                () -> settlementService.completeSettlement(
                        otherMember.getId(), group.getId(), pending.getId()
                )
        );

        Settlement completed = settlementService.completeSettlement(
                recipient.getId(), group.getId(), pending.getId()
        );
        assertEquals(SettlementStatus.COMPLETED, completed.getStatus());
        assertNotNull(completed.getSettledAt());
        assertThrows(
                IllegalStateException.class,
                () -> settlementService.cancelSettlement(
                        sender.getId(), group.getId(), pending.getId()
                )
        );
    }

    @Test
    void cancellingPendingSettlementDoesNotSetSettledAt() {
        User sender = saveUser("sender@example.test");
        User recipient = saveUser("recipient@example.test");
        var group = groupService.createGroup(sender.getId(), "Trip", null);
        addMember(group.getId(), recipient.getId());
        Settlement pending = settlementService.recordSettlement(
                sender.getId(),
                new CreateSettlementCommand(
                        group.getId(),
                        sender.getId(),
                        recipient.getId(),
                        new BigDecimal("2.0000"),
                        null,
                        "cash"
                )
        );

        Settlement cancelled = settlementService.cancelSettlement(
                sender.getId(), group.getId(), pending.getId()
        );

        assertEquals(SettlementStatus.CANCELLED, cancelled.getStatus());
        assertNull(cancelled.getSettledAt());
    }

    private User saveUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("x".repeat(60));
        user.setDisplayName("Test user");
        return userRepository.save(user);
    }

    private void addMember(Long groupId, Long userId) {
        GroupMember member = new GroupMember();
        member.setId(new GroupMemberId(groupId, userId));
        member.setRole(GroupRole.MEMBER);
        member.setStatus(MembershipStatus.ACTIVE);
        groupMemberRepository.save(member);
    }
}
