package com.fairsplit.repository;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
@ActiveProfiles("test")
class GroupMemberRepositoryTests {

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Test
    void persistsMembershipByCompositeKey() {
        GroupMemberId id = new GroupMemberId(12L, 34L);
        GroupMember member = new GroupMember();
        member.setId(id);
        member.setRole(GroupRole.OWNER);
        member.setStatus(MembershipStatus.ACTIVE);

        groupMemberRepository.saveAndFlush(member);

        GroupMember loaded = groupMemberRepository.findById(id).orElseThrow();
        assertEquals(GroupRole.OWNER, loaded.getRole());
        assertEquals(MembershipStatus.ACTIVE, loaded.getStatus());
        assertEquals(12L, loaded.getId().getGroupId());
        assertEquals(34L, loaded.getId().getUserId());
    }
}
