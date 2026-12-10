package com.brewery.web.security;

import com.brewery.web.model.Role;
import com.brewery.web.model.User;
import com.brewery.web.model.UserRole;
import com.brewery.web.model.record.RecordStatus;
import com.brewery.web.user.AuthSessionUser;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AuthSessionFilterTest {
    private final AuthSessionFilter filter = new AuthSessionFilter();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void loginRemainsAvailableWithoutAnExistingSessionUnderAContextPath() throws Exception {
        var request = new MockHttpServletRequest("POST", "/crm/auth/login");
        request.setContextPath("/crm");
        var response = new MockHttpServletResponse();
        var chain = mock(jakarta.servlet.FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void missingSessionReturnsAnUncachedSignInResponseWithoutCreatingASession() throws Exception {
        var request = protectedRequest();
        var response = new MockHttpServletResponse();
        var chain = mock(jakarta.servlet.FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        var reply = mapper.readTree(response.getContentAsString());
        assertThat(reply.get("success").asBoolean()).isFalse();
        assertThat(reply.get("message").asString()).containsIgnoringCase("sign in");
        assertThat(request.getSession(false)).isNull();
        verifyNoInteractions(chain);
    }

    @Test
    void companyAdminCannotReachPlatformAdminActions() throws Exception {
        var request = protectedRequest();
        request.getSession().setAttribute(AuthSessionUser.AUTH_SESSION_USER, userWithRole(Role.Name.COMPANY_ADMIN));
        var response = new MockHttpServletResponse();
        var chain = mock(jakarta.servlet.FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(request.getAttribute(AuthSessionUser.AUTH_SESSION_USER)).isNull();
        verifyNoInteractions(chain);
    }

    @Test
    void platformAdminSessionPassesTheAuthenticatedUserToTheController() throws Exception {
        var request = protectedRequest();
        User admin = userWithRole(Role.Name.SUPER_ADMIN);
        request.getSession().setAttribute(AuthSessionUser.AUTH_SESSION_USER, admin);
        var response = new MockHttpServletResponse();
        var chain = mock(jakarta.servlet.FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(request.getAttribute(AuthSessionUser.AUTH_SESSION_USER)).isSameAs(admin);
    }

    private static MockHttpServletRequest protectedRequest() {
        return new MockHttpServletRequest("GET", "/auth/companies");
    }

    private static User userWithRole(Role.Name name) {
        UUID id = UUID.randomUUID();
        var role = new UserRole(null, null, RecordStatus.ACTIVE, UUID.randomUUID(), name.toString(), id);
        return User.builder().withUserId(id).withRoles(List.of(role)).build();
    }
}
