package com.sakthi.mis;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * mis.security.mode=ad without a real domain controller: the AD URL points at a closed local port, so every AD
 * sign-in fails. This checks the parts MIS owns: break-glass local admin, AD users needing no MIS password,
 * and MIS refusing to set passwords that AD manages. A successful AD sign-in needs the company's AD to test.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:adtest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "mis.security.mode=ad",
        "mis.security.ad-domain=corp.test",
        "mis.security.ad-url=ldap://127.0.0.1:1",
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdModeTest {

    private static final String PASSWORD = "Test-Pass-123";

    @Autowired MockMvc mvc;

    @Test
    void modeIsPublicAndReportsAd() throws Exception {
        mvc.perform(get("/api/auth/mode")).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ad"));
    }

    @Test
    void onlyTheBreakGlassAdminIsSeededAndKeepsItsLocalPassword() throws Exception {
        login("admin", PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.localPassword").value(true));
        // approver/officer/viewer demo accounts are not created in AD mode, and "approver" is not a local account
        login("approver", PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void adUserIsCreatedWithoutPasswordAndMisWillNotSetOne() throws Exception {
        MockHttpSession admin = (MockHttpSession) login("admin", PASSWORD).andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);

        String body = mvc.perform(post("/api/users").session(admin).with(csrf()).contentType("application/json")
                        .content("{\"username\":\"rkumar\",\"displayName\":\"R Kumar, QA\",\"role\":\"APPROVER\",\"password\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.localPassword").value(false))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mvc.perform(post("/api/users/" + id + "/password").session(admin).with(csrf()).contentType("application/json")
                        .content("{\"password\":\"Another-Pass-1\"}"))
                .andExpect(status().isBadRequest());

        // AD is unreachable here, so the AD user cannot sign in; no MIS password exists to fall back on.
        login("rkumar", "anything-at-all").andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions login(String user, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                .content("{\"username\":\"" + user + "\",\"password\":\"" + password + "\"}"));
    }
}
