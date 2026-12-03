package com.fairsplit.service;

import com.fairsplit.domain.ExpenseGroup;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.User;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class GroupServiceTests {

    @Autowired
    private GroupService groupService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Test
    void createsGroupAndActiveOwnerMembershipInOneOperation() {
        User creator = userRepository.save(createUser("creator@example.test"));

        ExpenseGroup group = groupService.createGroup(creator.getId(), "Trip", null);

        GroupMember owner = groupMemberRepository.findById(
                new GroupMemberId(group.getId(), creator.getId())
        ).orElseThrow();
        assertEquals(creator.getId(), group.getCreatedByUserId());
        assertEquals(GroupRole.OWNER, owner.getRole());
        assertEquals(MembershipStatus.ACTIVE, owner.getStatus());
    }

    @Test
    void deniesGroupAccessToNonMembers() {
        User creator = userRepository.save(createUser("creator@example.test"));
        User outsider = userRepository.save(createUser("outsider@example.test"));
        ExpenseGroup group = groupService.createGroup(creator.getId(), "Trip", null);

        assertThrows(
                AccessDeniedException.class,
                () -> groupService.getGroupForActiveMember(group.getId(), outsider.getId())
        );
    }

    @Test
    void rejectsCreationWhenCreatorDoesNotExist() {
        assertThrows(
                EntityNotFoundException.class,
                () -> groupService.createGroup(987654L, "Trip", null)
        );
    }

    private User createUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("x".repeat(60));
        user.setDisplayName("Test user");
        return user;
    }
}
