package com.fairsplit.service;

import com.fairsplit.domain.GroupActivity;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.repository.GroupActivityRepository;
import com.fairsplit.repository.GroupMemberRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class GroupActivityService {

    private final GroupActivityRepository groupActivityRepository;
    private final GroupMemberRepository groupMemberRepository;

    public GroupActivityService(
            GroupActivityRepository groupActivityRepository,
            GroupMemberRepository groupMemberRepository
    ) {
        this.groupActivityRepository = groupActivityRepository;
        this.groupMemberRepository = groupMemberRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long groupId, Long actorUserId, GroupActivityType eventType, String summary) {
        GroupActivity activity = new GroupActivity();
        activity.setGroupId(groupId);
        activity.setActorUserId(actorUserId);
        activity.setEventType(eventType);
        activity.setSummary(summary);
        groupActivityRepository.save(activity);
    }

    @Transactional(readOnly = true)
    public List<GroupActivity> getRecentActivities(Long groupId, Long userId) {
        if (groupId == null || userId == null
                || !groupMemberRepository.existsById_GroupIdAndId_UserIdAndStatus(
                        groupId, userId, MembershipStatus.ACTIVE)) {
            throw new AccessDeniedException("Active group membership is required.");
        }
        return groupActivityRepository.findTop100ByGroupIdOrderByCreatedAtDescIdDesc(groupId);
    }
}
