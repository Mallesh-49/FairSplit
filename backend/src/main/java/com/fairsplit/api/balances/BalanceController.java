package com.fairsplit.api.balances;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.service.BalanceService;
import com.fairsplit.service.MemberBalance;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/groups/{groupId}/balances")
public class BalanceController {

    private final BalanceService balanceService;

    public BalanceController(BalanceService balanceService) {
        this.balanceService = balanceService;
    }

    @GetMapping
    public List<MemberBalance> getBalances(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return balanceService.getBalancesForMember(groupId, AuthenticatedUser.id(jwt));
    }
}
