package com.fairsplit.api.invitations;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.service.CreatedInvitation;
import com.fairsplit.service.InvitationAcceptance;
import com.fairsplit.service.InvitationService;
import com.fairsplit.service.InvitationSummary;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class InvitationController {

    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @PostMapping("/api/groups/{groupId}/invitations")
    public ResponseEntity<CreatedInvitation> createInvitation(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @Valid @RequestBody CreateInvitationRequest request
    ) {
        CreatedInvitation invitation = invitationService.createInvitation(
                groupId,
                AuthenticatedUser.id(jwt),
                request.invitedEmail()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(invitation);
    }

    @GetMapping("/api/groups/{groupId}/invitations")
    public List<InvitationSummary> getInvitations(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return invitationService.listInvitations(groupId, AuthenticatedUser.id(jwt));
    }

    @DeleteMapping("/api/groups/{groupId}/invitations/{invitationId}")
    public InvitationSummary revokeInvitation(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long invitationId
    ) {
        return invitationService.revokeInvitation(
                groupId,
                invitationId,
                AuthenticatedUser.id(jwt)
        );
    }

    @PostMapping("/api/invitations/accept")
    public InvitationAcceptance acceptInvitation(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AcceptInvitationRequest request
    ) {
        return invitationService.acceptInvitation(
                request.token(),
                AuthenticatedUser.id(jwt)
        );
    }
}
