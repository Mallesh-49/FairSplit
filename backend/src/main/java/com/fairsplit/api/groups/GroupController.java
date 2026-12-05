package com.fairsplit.api.groups;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.domain.ExpenseGroup;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.service.GroupMembershipService;
import com.fairsplit.service.GroupService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;
    private final GroupMembershipService groupMembershipService;

    public GroupController(GroupService groupService, GroupMembershipService groupMembershipService) {
        this.groupService = groupService;
        this.groupMembershipService = groupMembershipService;
    }

    @PostMapping
    public ResponseEntity<GroupResponse> createGroup(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateGroupRequest request
    ) {
        ExpenseGroup group = groupService.createGroup(
                AuthenticatedUser.id(jwt),
                request.name(),
                request.description()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(GroupResponse.from(group));
    }

    @GetMapping
    public List<GroupResponse> getGroups(@AuthenticationPrincipal Jwt jwt) {
        return groupService.getGroupsForMember(AuthenticatedUser.id(jwt)).stream()
                .map(GroupResponse::from)
                .toList();
    }

    @GetMapping("/{groupId}")
    public GroupResponse getGroup(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return GroupResponse.from(groupService.getGroupForActiveMember(
                groupId,
                AuthenticatedUser.id(jwt)
        ));
    }

    @GetMapping("/{groupId}/members")
    public List<GroupMemberResponse> getMembers(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return groupService.getActiveMembersForMember(groupId, AuthenticatedUser.id(jwt)).stream()
                .map(GroupMemberResponse::from)
                .toList();
    }

    @PatchMapping("/{groupId}/members/{memberUserId}/role")
    public GroupMemberResponse updateMemberRole(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long memberUserId,
            @Valid @RequestBody UpdateGroupMemberRoleRequest request
    ) {
        GroupMember member = groupMembershipService.updateMemberRole(
                AuthenticatedUser.id(jwt),
                groupId,
                memberUserId,
                request.role()
        );
        return GroupMemberResponse.from(member);
    }

    @PatchMapping("/{groupId}/owner")
    public GroupMemberResponse transferOwnership(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @Valid @RequestBody TransferGroupOwnershipRequest request
    ) {
        GroupMember newOwner = groupMembershipService.transferOwnership(
                AuthenticatedUser.id(jwt),
                groupId,
                request.newOwnerUserId()
        );
        return GroupMemberResponse.from(newOwner);
    }

    @DeleteMapping("/{groupId}/members/{memberUserId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long memberUserId
    ) {
        groupMembershipService.removeMember(AuthenticatedUser.id(jwt), groupId, memberUserId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{groupId}/members/me")
    public ResponseEntity<Void> leaveGroup(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        groupMembershipService.leaveGroup(AuthenticatedUser.id(jwt), groupId);
        return ResponseEntity.noContent().build();
    }
}
