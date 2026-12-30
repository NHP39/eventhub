package com.eventbooking.security;

import com.eventbooking.controller.SystemConfigController;
import com.eventbooking.service.SystemConfigService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SystemConfigController.class)
@Import(SecurityConfig.class)
class AdminAccessTest {
    @Autowired MockMvc mvc;
    @MockBean JwtAuthenticationFilter jwt;
    @MockBean SystemConfigService configs;

    @BeforeEach
    void simulateAuthenticatedPrincipal() throws Exception {
        doAnswer(call -> {
            ServletRequest request = call.getArgument(0);
            ServletResponse response = call.getArgument(1);
            FilterChain chain = call.getArgument(2);
            if (request.getAttribute("role") instanceof String role) {
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken("account", null,
                                AuthorityUtils.createAuthorityList("ROLE_" + role)));
            }
            chain.doFilter(request, response);
            return null;
        }).when(jwt).doFilter(any(), any(), any());
    }

    @Test
    void adminRoutesRejectBothNonAdminRolesBeforeControllerDispatch() throws Exception {
        var routes = List.of("GET /api/admin/users", "GET /api/admin/organizer-requests",
                "PATCH /api/admin/users/1/role", "GET /api/configs", "PUT /api/configs/SERVICE_FEE",
                "GET /api/payment/all", "POST /api/payment/1/confirm-refund", "POST /api/finance/requests/1/decision",
                "PUT /api/event-cancellations/1/review", "POST /api/upload/venues/1/image",
                "POST /api/upload/venues/1/seat-map", "POST /api/venues", "PUT /api/venues/1",
                "DELETE /api/venues/1", "POST /api/zones", "PUT /api/zones/1", "DELETE /api/zones/1");
        for (String route : routes) {
            String[] parts = route.split(" ");
            HttpMethod method = HttpMethod.valueOf(parts[0]);
            mvc.perform(request(method, parts[1])).andExpect(status().isUnauthorized());
            for (String role : List.of("USER", "MANAGER")) {
                mvc.perform(request(method, parts[1]).requestAttr("role", role))
                        .andExpect(status().isForbidden());
            }
        }
        verifyNoInteractions(configs);
    }

    @Test
    void publicAndAdminConfigAccessStillWork() throws Exception {
        mvc.perform(get("/api/configs/public")).andExpect(status().isOk());
        mvc.perform(get("/api/configs").requestAttr("role", "ADMIN")).andExpect(status().isOk());
        verify(configs).getPublicConfigs();
        verify(configs).getAllConfigs();
    }

    @Test
    void financeRoutesRejectOrdinaryUsers() throws Exception {
        for (String path : List.of("/api/finance", "/api/finance/events/1", "/api/finance/requests/1")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).requestAttr("role", "USER")).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/finance/events/1/requests").requestAttr("role", "USER"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/finance/events/1/requests").requestAttr("role", "ADMIN"))
                .andExpect(status().isForbidden());
    }
}
