package scaler.project.ecommercemasterbackendproject.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// checks the redirect we send to auth0, without following it
@SpringBootTest(properties = {"auth0.domain=test-tenant.auth0.com", "auth0.client-id=test-client"})
@AutoConfigureMockMvc
class SocialLoginRedirectIT {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void startingGoogleLoginRedirectsStraightToGoogleConnection() throws Exception {
        MvcResult result = mockMvc.perform(get("/auth/customer/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String location = result.getResponse().getRedirectedUrl();
        assertNotNull(location);
        UriComponents uri = UriComponentsBuilder.fromUriString(location).build();
        // never quietly reuse the account auth0 remembers, the customer picks the google account
        assertEquals("login", uri.getQueryParams().getFirst("prompt"));

        assertEquals("test-tenant.auth0.com", uri.getHost());
        assertEquals("/authorize", uri.getPath());
        assertEquals("test-client", uri.getQueryParams().getFirst("client_id"));
        // skips auth0's own login page
        assertEquals("google-oauth2", uri.getQueryParams().getFirst("connection"));
        // csrf protection, replay protection and pkce
        assertNotNull(uri.getQueryParams().getFirst("state"));
        assertNotNull(uri.getQueryParams().getFirst("nonce"));
        assertNotNull(uri.getQueryParams().getFirst("code_challenge"));
        assertEquals("S256", uri.getQueryParams().getFirst("code_challenge_method"));
    }

    @Test
    void unknownProviderIsNotRedirected() throws Exception {
        mockMvc.perform(get("/auth/customer/oauth2/authorization/github"))
                .andExpect(result -> assertFalse(result.getResponse().getStatus() >= 300
                        && result.getResponse().getStatus() < 400, "should not redirect anywhere"));
    }

    @Test
    void callbackWithoutStartedLoginGoesToFrontendWithError() throws Exception {
        MvcResult result = mockMvc.perform(get("/auth/customer/oauth2/callback/google")
                        .param("code", "fake").param("state", "fake"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String location = result.getResponse().getRedirectedUrl();
        assertNotNull(location);
        assertTrue(location.contains("error=login_failed"), location);
        // without a frontend the flow ends on the app's own result page, on whatever address it runs
        assertTrue(location.startsWith("/auth/login-result.html?"), location);
    }

    @Test
    void resultPageIsServedWithoutLogin() throws Exception {
        MvcResult result = mockMvc.perform(get("/auth/login-result.html"))
                .andExpect(status().isOk())
                .andReturn();
        String html = result.getResponse().getContentAsString();
        assertTrue(result.getResponse().getContentType().startsWith("text/html"), result.getResponse().getContentType());
        // it exchanges the one-time code itself
        assertTrue(html.contains("/auth/customer/token"));
    }

    @Test
    void linkTicketIsKeptForTheCallbackAndClearedByANormalLogin() throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult linkStart = mockMvc.perform(get("/auth/customer/oauth2/authorization/google").param("link_ticket", "ticket-1").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(request().sessionAttribute("auth0.linkTicket", "ticket-1"))
                .andReturn();
        // linking must not silently reuse the account auth0 remembers either
        assertEquals("login", UriComponentsBuilder.fromUriString(linkStart.getResponse().getRedirectedUrl())
                .build().getQueryParams().getFirst("prompt"));

        // the customer gave up and later just logs in, that must not become a link
        mockMvc.perform(get("/auth/customer/oauth2/authorization/google").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(request().sessionAttribute("auth0.linkTicket", (Object) null));
    }
}
