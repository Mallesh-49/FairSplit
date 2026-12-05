package com.fairsplit.service;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.Settlement;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.domain.enums.SettlementStatus;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.SettlementRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SettlementService {

    private final SettlementRepository settlementRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupService groupService;
    private final GroupActivityService groupActivityService;

    public SettlementService(
            SettlementRepository settlementRepository,
            GroupMemberRepository groupMemberRepository,
            GroupService groupService,
            GroupActivityService groupActivityService
    ) {
        this.settlementRepository = settlementRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.groupService = groupService;
        this.groupActivityService = groupActivityService;
    }

    @Transactional
    public Settlement recordSettlement(Long recorderUserId, CreateSettlementCommand command) {
        if (command == null || command.groupId() == null) {
            throw new IllegalArgumentException("Settlement group is required.");
        }
        groupService.getGroupForActiveMember(command.groupId(), recorderUserId);

        if (command.fromUserId() == null || command.toUserId() == null
                || command.fromUserId().equals(command.toUserId())) {
            throw new IllegalArgumentException("Settlement parties must be distinct group members.");
        }

        Set<Long> activeMemberIds = groupMemberRepository
                .findAllById_GroupIdAndStatus(command.groupId(), MembershipStatus.ACTIVE)
                .stream()
                .map(GroupMember::getId)
                .map(id -> id.getUserId())
                .collect(Collectors.toSet());
        if (!activeMemberIds.contains(command.fromUserId())
                || !activeMemberIds.contains(command.toUserId())) {
            throw new IllegalArgumentException("Both settlement parties must be active group members.");
        }

        BigDecimal amount = FinancialValues.normalizeAmount(command.amount(), "Settlement amount");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Settlement amount must be positive.");
        }
        String currency = FinancialValues.normalizeCurrency(command.currency());
        if (command.note() != null && command.note().length() > 255) {
            throw new IllegalArgumentException("Settlement note must not exceed 255 characters.");
        }

        Settlement settlement = new Settlement();
        settlement.setGroupId(command.groupId());
        settlement.setFromUserId(command.fromUserId());
        settlement.setToUserId(command.toUserId());
        settlement.setRecordedByUserId(recorderUserId);
        settlement.setAmount(amount);
        settlement.setCurrency(currency);
        settlement.setNote(command.note());
        settlement.setStatus(SettlementStatus.PENDING);
        Settlement saved = settlementRepository.save(settlement);
        groupActivityService.record(
                command.groupId(),
                recorderUserId,
                GroupActivityType.SETTLEMENT_RECORDED,
                "Recorded a settlement of " + amount + " " + currency
        );
        return saved;
    }

    @Transactional
    public Settlement completeSettlement(Long actorUserId, Long groupId, Long settlementId) {
        Settlement settlement = getPendingSettlementForParty(actorUserId, groupId, settlementId);
        settlement.setStatus(SettlementStatus.COMPLETED);
        settlement.setSettledAt(LocalDateTime.now(Clock.systemUTC()));
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.SETTLEMENT_COMPLETED,
                "Completed a settlement of " + settlement.getAmount() + " " + settlement.getCurrency()
        );
        return settlement;
    }

    @Transactional
    public Settlement cancelSettlement(Long actorUserId, Long groupId, Long settlementId) {
        Settlement settlement = getPendingSettlementForParty(actorUserId, groupId, settlementId);
        settlement.setStatus(SettlementStatus.CANCELLED);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.SETTLEMENT_CANCELLED,
                "Cancelled a settlement of " + settlement.getAmount() + " " + settlement.getCurrency()
        );
        return settlement;
    }

    @Transactional(readOnly = true)
    public java.util.List<Settlement> getSettlementsForMember(Long groupId, Long userId) {
        groupService.getGroupForActiveMember(groupId, userId);
        return settlementRepository.findAllByGroupIdOrderByCreatedAtDesc(groupId);
    }

    private Settlement getPendingSettlementForParty(Long actorUserId, Long groupId, Long settlementId) {
        if (settlementId == null) {
            throw new IllegalArgumentException("Settlement ID is required.");
        }
        groupService.getGroupForActiveMember(groupId, actorUserId);
        Settlement settlement = settlementRepository.findByIdAndGroupIdForUpdate(settlementId, groupId)
                .orElseThrow(() -> new EntityNotFoundException("Settlement was not found."));
        if (!actorUserId.equals(settlement.getFromUserId())
                && !actorUserId.equals(settlement.getToUserId())) {
            throw new AccessDeniedException("Only a settlement party may change its status.");
        }
        if (settlement.getStatus() != SettlementStatus.PENDING) {
            throw new IllegalStateException("Only pending settlements may be completed or cancelled.");
        }
        return settlement;
    }
}
