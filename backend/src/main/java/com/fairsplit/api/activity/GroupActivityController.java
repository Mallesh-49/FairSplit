package com.fairsplit.api.activity;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.service.GroupActivityService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/groups/{groupId}/activities")
public class GroupActivityController {

    private final GroupActivityService groupActivityService;

    public GroupActivityController(GroupActivityService groupActivityService) {
        this.groupActivityService = groupActivityService;
    }

    @GetMapping
    public List<GroupActivityResponse> getRecentActivities(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return groupActivityService.getRecentActivities(
                        groupId,
                        AuthenticatedUser.id(jwt)
                ).stream()
                .map(GroupActivityResponse::from)
                .toList();
    }
}
