package com.fairsplit.api.settlements;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.domain.Settlement;
import com.fairsplit.service.SettlementService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/groups/{groupId}/settlements")
public class SettlementController {

    private final SettlementService settlementService;

    public SettlementController(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @PostMapping
    public ResponseEntity<SettlementResponse> recordSettlement(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @Valid @RequestBody CreateSettlementRequest request
    ) {
        Settlement settlement = settlementService.recordSettlement(
                AuthenticatedUser.id(jwt),
                request.toCommand(groupId)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(SettlementResponse.from(settlement));
    }

    @GetMapping
    public List<SettlementResponse> getSettlements(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return settlementService.getSettlementsForMember(groupId, AuthenticatedUser.id(jwt)).stream()
                .map(SettlementResponse::from)
                .toList();
    }

    @PostMapping("/{settlementId}/complete")
    public SettlementResponse completeSettlement(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long settlementId
    ) {
        return SettlementResponse.from(settlementService.completeSettlement(
                AuthenticatedUser.id(jwt),
                groupId,
                settlementId
        ));
    }

    @PostMapping("/{settlementId}/cancel")
    public SettlementResponse cancelSettlement(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long settlementId
    ) {
        return SettlementResponse.from(settlementService.cancelSettlement(
                AuthenticatedUser.id(jwt),
                groupId,
                settlementId
        ));
    }
}
