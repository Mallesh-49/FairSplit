package com.fairsplit.api.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.isEmptyString;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registersAndLogsInWithBearerTokensWithoutExposingPasswordData() throws Exception {
        String email = uniqueEmail();
        String password = "a-secure-test-password";

        MvcResult registration = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "email", email.toUpperCase(),
                                "displayName", "Test User",
                                "password", password
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken", not(isEmptyString())))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn();

        JsonNode registered = objectMapper.readTree(registration.getResponse().getContentAsByteArray());
        String token = registered.path("accessToken").asText();
        mockMvc.perform(get("/api/groups").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(isEmptyString())));
    }

    @Test
    void rejectsUnauthenticatedProtectedRequestsAndInvalidCredentials() throws Exception {
        mockMvc.perform(get("/api/groups"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"invalid","displayName":"Test","password":"short"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "email", uniqueEmail(),
                                "password", "a-secure-test-password"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password."));
    }

    @Test
    void preventsOneAccountFromAccessingAnotherAccountsGroup() throws Exception {
        String ownerToken = register(uniqueEmail());
        String outsiderToken = register(uniqueEmail());
        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Private trip","description":null}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long groupId = objectMapper.readTree(groupResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();

        mockMvc.perform(get("/api/groups/{groupId}", groupId)
                        .header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void managesGroupBudgetsWithCurrencyNormalizationAndRoleChecks() throws Exception {
        String ownerEmail = uniqueEmail();
        String ownerToken = register(ownerEmail);
        String outsiderToken = register(uniqueEmail());
        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Budget group","description":null}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long groupId = objectMapper.readTree(groupResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();
        String memberEmail = uniqueEmail();
        String memberToken = inviteAndAccept(ownerToken, groupId, memberEmail);
        String adminEmail = uniqueEmail();
        String adminToken = inviteAndAccept(ownerToken, groupId, adminEmail);
        long adminId = userFromTokenResponse(adminEmail).path("user").path("id").asLong();

        mockMvc.perform(patch("/api/groups/{groupId}/members/{memberUserId}/role", groupId, adminId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role":"ADMIN"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        mockMvc.perform(put("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"usd","monthlyLimit":"500.00"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.monthlyLimit").value(500.0));

        mockMvc.perform(put("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"EUR","monthlyLimit":"200"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("EUR"));
        mockMvc.perform(get("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.currency == 'USD')].currency").value(contains("USD")));
        mockMvc.perform(put("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"EUR","monthlyLimit":"200"}
                                """))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"USD","monthlyLimit":"0"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"usd","monthlyLimit":"750"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(750.0));
        mockMvc.perform(delete("/api/groups/{groupId}/budgets/{currency}", groupId, "USD")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/groups/{groupId}/budgets/{currency}", groupId, "EUR")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void groupActivityFeedIsScopedToMembersAndIncludesRecentActions() throws Exception {
        String ownerToken = register(uniqueEmail());
        String outsiderToken = register(uniqueEmail());
        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Activity group","description":null}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long groupId = objectMapper.readTree(groupResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();

        mockMvc.perform(put("/api/groups/{groupId}/budgets", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"USD","monthlyLimit":"100"}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/groups/{groupId}/activities", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].eventType").value("BUDGET_CREATED"))
                .andExpect(jsonPath("$[0].summary").value("Set USD monthly budget to 100.0000"))
                .andExpect(jsonPath("$[1].eventType").value("GROUP_CREATED"));
        mockMvc.perform(get("/api/groups/{groupId}/activities", groupId)
                        .header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void transfersOwnershipThroughTheAuthenticatedGroupApi() throws Exception {
        String ownerEmail = uniqueEmail();
        String ownerToken = register(ownerEmail);
        long ownerId = userFromTokenResponse(ownerEmail).path("user").path("id").asLong();
        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Friends","description":null}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long groupId = objectMapper.readTree(groupResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();
        String nextOwnerEmail = uniqueEmail();
        String nextOwnerToken = inviteAndAccept(ownerToken, groupId, nextOwnerEmail);
        long nextOwnerId = userFromTokenResponse(nextOwnerEmail).path("user").path("id").asLong();

        mockMvc.perform(patch("/api/groups/{groupId}/owner", groupId)
                        .header("Authorization", "Bearer " + nextOwnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("newOwnerUserId", ownerId))))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/groups/{groupId}/owner", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("newOwnerUserId", nextOwnerId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(nextOwnerId))
                .andExpect(jsonPath("$.role").value("OWNER"));
        mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId == " + ownerId + ")].role").value(contains("ADMIN")))
                .andExpect(jsonPath("$[?(@.userId == " + nextOwnerId + ")].role").value(contains("OWNER")));
    }

    @Test
    void recurringExpenseReminderCreatesAnExpenseOnlyAfterConfirmation() throws Exception {
        String ownerEmail = uniqueEmail();
        String ownerToken = register(ownerEmail);
        long ownerId = userFromTokenResponse(ownerEmail).path("user").path("id").asLong();
        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Home","description":null}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long groupId = objectMapper.readTree(groupResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();
        String dueDate = LocalDate.now(Clock.systemUTC()).minusDays(1).toString();
        Map<String, Object> template = Map.of(
                "paidByUserId", ownerId,
                "description", "Rent",
                "category", "Housing",
                "amount", "100.00",
                "currency", "USD",
                "splitType", "EQUAL",
                "expenseDate", dueDate,
                "participants", List.of(Map.of("userId", ownerId))
        );

        MvcResult scheduleResult = mockMvc.perform(post(
                                "/api/groups/{groupId}/recurring-expenses",
                                groupId
                        )
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "template", template,
                                "frequency", "WEEKLY"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextDueDate").value(dueDate))
                        .andExpect(jsonPath("$.participants[0].userId").value(ownerId))
                .andReturn();
        long scheduleId = objectMapper.readTree(scheduleResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();
        Map<String, Object> updatedTemplate = Map.of(
                        "paidByUserId", ownerId,
                        "description", "Updated rent",
                        "category", "Housing",
                        "amount", "125.00",
                        "currency", "USD",
                        "splitType", "EQUAL",
                        "expenseDate", dueDate,
                        "participants", List.of(Map.of("userId", ownerId))
        );
        mockMvc.perform(put(
                                        "/api/groups/{groupId}/recurring-expenses/{scheduleId}",
                                        groupId,
                                        scheduleId
                                )
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsBytes(Map.of(
                                        "template", updatedTemplate,
                                        "frequency", "MONTHLY"
                                ))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.description").value("Updated rent"))
                        .andExpect(jsonPath("$.amount").value(125.0))
                        .andExpect(jsonPath("$.frequency").value("MONTHLY"))
                        .andExpect(jsonPath("$.nextDueDate").value(dueDate))
                        .andExpect(jsonPath("$.participants[0].userId").value(ownerId));
        mockMvc.perform(get("/api/groups/{groupId}/expenses", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(post(
                                "/api/groups/{groupId}/recurring-expenses/{scheduleId}/confirm",
                                groupId,
                                scheduleId
                        )
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("expectedDueDate", dueDate))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("Updated rent"))
                .andExpect(jsonPath("$.expenseDate").value(dueDate));
        mockMvc.perform(post(
                                "/api/groups/{groupId}/recurring-expenses/{scheduleId}/confirm",
                                groupId,
                                scheduleId
                        )
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("expectedDueDate", dueDate))))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/groups/{groupId}/expenses", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void managesGroupRolesAndMembershipThroughTheBearerApi() throws Exception {
        String ownerEmail = uniqueEmail();
        String ownerToken = register(ownerEmail);
        long ownerId = userFromTokenResponse(ownerEmail).path("user").path("id").asLong();
        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Friends","description":null}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long groupId = objectMapper.readTree(groupResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();

        String firstMemberEmail = uniqueEmail();
        String secondMemberEmail = uniqueEmail();
        String firstMemberToken = inviteAndAccept(ownerToken, groupId, firstMemberEmail);
        String secondMemberToken = inviteAndAccept(ownerToken, groupId, secondMemberEmail);
        long firstMemberId = userFromTokenResponse(firstMemberEmail).path("user").path("id").asLong();
        long secondMemberId = userFromTokenResponse(secondMemberEmail).path("user").path("id").asLong();

        mockMvc.perform(patch("/api/groups/{groupId}/members/{memberId}/role", groupId, firstMemberId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("role", "ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        mockMvc.perform(patch("/api/groups/{groupId}/members/{memberId}/role", groupId, secondMemberId)
                        .header("Authorization", "Bearer " + firstMemberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("role", "ADMIN"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/groups/{groupId}/members/{memberId}/role", groupId, firstMemberId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("role", "MEMBER"))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/groups/{groupId}/members/{memberId}", groupId, secondMemberId)
                        .header("Authorization", "Bearer " + firstMemberToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/groups/{groupId}/members/{memberId}", groupId, firstMemberId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/groups/{groupId}/members/me", groupId)
                        .header("Authorization", "Bearer " + secondMemberToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$[0].userId").value(ownerId));
        mockMvc.perform(get("/api/groups/{groupId}", groupId)
                        .header("Authorization", "Bearer " + secondMemberToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/groups/{groupId}/members/me", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isConflict());
    }

    @Test
    void exposesInvitationsExpensesBalancesAndSettlementsThroughTheBearerApi() throws Exception {
        String ownerEmail = uniqueEmail();
        String inviteeEmail = uniqueEmail();
        String ownerToken = register(ownerEmail);
        JsonNode owner = userFromTokenResponse(ownerEmail);
        long ownerId = owner.path("user").path("id").asLong();

        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Weekend","description":"Trip"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long groupId = objectMapper.readTree(groupResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();

        MvcResult invitationResult = mockMvc.perform(post("/api/groups/{groupId}/invitations", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("invitedEmail", inviteeEmail))))
                .andExpect(status().isCreated())
                .andReturn();
        String invitationToken = objectMapper
                .readTree(invitationResult.getResponse().getContentAsByteArray())
                .path("token")
                .asText();

        String inviteeAccessToken = register(inviteeEmail);
        JsonNode invitee = userFromTokenResponse(inviteeEmail);
        long inviteeId = invitee.path("user").path("id").asLong();
        mockMvc.perform(post("/api/invitations/accept")
                        .header("Authorization", "Bearer " + inviteeAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("token", invitationToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                        .header("Authorization", "Bearer " + inviteeAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        MvcResult expenseResult = mockMvc.perform(post("/api/groups/{groupId}/expenses", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "paidByUserId", ownerId,
                                "description", "Dinner",
                                "category", "Food",
                                "amount", "100.00",
                                "currency", "USD",
                                "splitType", "EQUAL",
                                "expenseDate", "2026-12-04",
                                "participants", List.of(
                                        Map.of("userId", ownerId),
                                        Map.of("userId", inviteeId)
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.splits.length()").value(2))
                .andReturn();
        long expenseId = objectMapper.readTree(expenseResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();
        mockMvc.perform(get("/api/groups/{groupId}/expenses", groupId)
                        .header("Authorization", "Bearer " + inviteeAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(expenseId));

        MvcResult settlementResult = mockMvc.perform(post("/api/groups/{groupId}/settlements", groupId)
                        .header("Authorization", "Bearer " + inviteeAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "fromUserId", inviteeId,
                                "toUserId", ownerId,
                                "amount", "50.00",
                                "currency", "USD",
                                "note", "Dinner share"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long settlementId = objectMapper
                .readTree(settlementResult.getResponse().getContentAsByteArray())
                .path("id")
                .asLong();

        mockMvc.perform(post(
                        "/api/groups/{groupId}/settlements/{settlementId}/complete",
                        groupId,
                        settlementId
                ).header("Authorization", "Bearer " + inviteeAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mockMvc.perform(get("/api/groups/{groupId}/balances", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].netBalance").value(0))
                .andExpect(jsonPath("$[1].netBalance").value(0));

        Map<String, Object> updatedExpense = Map.of(
                "paidByUserId", ownerId,
                "description", "Updated dinner",
                "category", "Food",
                "amount", "100.00",
                "currency", "USD",
                "splitType", "EQUAL",
                "expenseDate", "2026-12-04",
                "participants", List.of(
                        Map.of("userId", ownerId),
                        Map.of("userId", inviteeId)
                )
        );
        mockMvc.perform(put("/api/groups/{groupId}/expenses/{expenseId}", groupId, expenseId)
                        .header("Authorization", "Bearer " + inviteeAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(updatedExpense)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/groups/{groupId}/expenses/{expenseId}", groupId, expenseId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(updatedExpense)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Updated dinner"));
        mockMvc.perform(delete("/api/groups/{groupId}/expenses/{expenseId}", groupId, expenseId)
                        .header("Authorization", "Bearer " + inviteeAccessToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/groups/{groupId}/expenses/{expenseId}", groupId, expenseId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/groups/{groupId}/expenses", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/groups/{groupId}/balances", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].netBalance").value(-50))
                .andExpect(jsonPath("$[1].netBalance").value(50));
        mockMvc.perform(get("/api/groups/{groupId}/settlements", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(settlementId));
        mockMvc.perform(get("/api/groups/{groupId}/invitations", groupId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$[0].token").doesNotExist());
    }

    private String register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "email", email,
                                "displayName", "Test User",
                                "password", "a-secure-test-password"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray())
                .path("accessToken")
                .asText();
    }

    private JsonNode userFromTokenResponse(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "email", email,
                                "password", "a-secure-test-password"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private String inviteAndAccept(String ownerToken, long groupId, String email) throws Exception {
        MvcResult invitationResult = mockMvc.perform(post("/api/groups/{groupId}/invitations", groupId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("invitedEmail", email))))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(invitationResult.getResponse().getContentAsByteArray())
                .path("token")
                .asText();
        String memberToken = register(email);
        mockMvc.perform(post("/api/invitations/accept")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("token", token))))
                .andExpect(status().isOk());
        return memberToken;
    }

    private String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }
}
