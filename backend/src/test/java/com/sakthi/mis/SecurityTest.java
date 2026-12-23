package com.sakthi.mis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Role-based access through the real login flow, plus regressions for the audit findings. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityTest {

    private static final String PASSWORD = "Test-Pass-123"; // mis.security.initial-password in application-test.yml

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Value("${mis.storage-dir}") String storageDir;

    // ------------------------------------------------------------------ authentication

    @Test
    void anonymousRequestsAreRejected() throws Exception {
        mvc.perform(get("/api/reports/runs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/dashboard?from=2025-01-01&to=2025-01-07")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/schedule/recipients").with(csrf()).contentType("application/json")
                .content("{\"reportType\":\"MONTHLY_REJECTION\",\"email\":\"x@attacker.test\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/reports/WEEKLY_FOUNDRY/generate").with(csrf())).andExpect(status().isUnauthorized());
    }

    @Test
    void loginRejectsWrongPasswordAndReturnsProfile() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                .content("{\"username\":\"viewer\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
        MockHttpSession s = login("viewer");
        mvc.perform(get("/api/auth/me").session(s))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("viewer"))
                .andExpect(jsonPath("$.role").value("VIEWER"));
    }

    @Test
    void stateChangingCallsNeedCsrfToken() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(post("/api/schedule/recipients").session(admin).contentType("application/json")
                .content("{\"reportType\":\"MONTHLY_REJECTION\",\"email\":\"qa@plant.local\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        MockHttpSession s = login("viewer");
        mvc.perform(post("/api/auth/logout").session(s).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(s)).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ role matrix

    @Test
    void viewerCanReadButNotChange() throws Exception {
        MockHttpSession v = login("viewer");
        mvc.perform(get("/api/reports/runs").session(v)).andExpect(status().isOk());
        mvc.perform(get("/api/masters/products").session(v)).andExpect(status().isOk());
        mvc.perform(post("/api/reports/WEEKLY_FOUNDRY/generate").session(v).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(multipart("/api/imports/production").file(csvFile("2025-02-03")).session(v).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/schedule/recipients").session(v)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").session(v)).andExpect(status().isForbidden());
    }

    @Test
    void officerGeneratesButCannotApproveOrAdminister() throws Exception {
        MockHttpSession o = login("officer");
        long id = generate(o, "2025-03-03", "2025-03-09", null);
        signOff(o, id, true).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").session(o)).andExpect(status().isForbidden());
        mvc.perform(post("/api/schedule/run-now").session(o).with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    void approverSignsAsThemselvesAndApprovalIsFinal() throws Exception {
        long id = generate(login("officer"), "2025-04-07", "2025-04-13", null);
        MockHttpSession a = login("approver");
        signOff(a, id, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedBy").value("Quality Head (approver)"));
        // a second sign-off on an approved run is refused (no re-attribution, no remarks edits)
        signOff(a, id, false).andExpect(status().isConflict());
        signOff(a, id, true).andExpect(status().isConflict());
        mvc.perform(get("/api/schedule/recipients").session(a)).andExpect(status().isForbidden());
    }

    @Test
    void approvalIsRefusedWhenDataChangedSinceTheDraft() throws Exception {
        MockHttpSession o = login("officer");
        long id = generate(o, "2025-05-05", "2025-05-11", null);
        mvc.perform(multipart("/api/imports/production").file(csvFile("2025-05-06")).session(o).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.loadedRows").value(1));
        signOff(login("approver"), id, true).andExpect(status().isConflict());
    }

    @Test
    void adminManagesUsersAndRecipients() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(get("/api/schedule/recipients").session(admin)).andExpect(status().isOk());
        mvc.perform(post("/api/users").session(admin).with(csrf()).contentType("application/json")
                .content("{\"username\":\"newuser\",\"displayName\":\"New User\",\"role\":\"VIEWER\",\"password\":\"Another-Pass-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(get("/api/users").session(admin)).andExpect(status().isOk());
        // the last admin cannot lock everyone out
        long adminId = userId(admin, "admin");
        mvc.perform(put("/api/users/" + adminId).session(admin).with(csrf()).contentType("application/json")
                .content("{\"active\":false}")).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ path traversal regression

    @Test
    void partFilterCannotEscapeTheReportArchive() throws Exception {
        MockHttpSession o = login("officer");
        Path storage = Path.of(storageDir).toAbsolutePath().normalize();
        String body = mvc.perform(post("/api/reports/MONTHLY_REJECTION/generate").session(o).with(csrf())
                        .param("from", "2025-06-01").param("to", "2025-06-30").param("part", "/../../escaped")
                        .param("dept", "..\\..\\escaped"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode run = json.readTree(body);
        assertThat(run.get("status").asText()).isEqualTo("DRAFT");
        assertThat(run.get("pdfFile").asText()).doesNotContain("/").doesNotContain("\\").doesNotContain("..");
        assertThat(storage.resolve(run.get("pdfFile").asText())).exists();
        try (Stream<Path> parent = Files.list(storage.getParent())) {
            assertThat(parent.map(p -> p.getFileName().toString())).noneMatch(n -> n.startsWith("escaped"));
        }
    }

    // ------------------------------------------------------------------ helpers

    @Test
    void userChangesOwnPassword() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(post("/api/users").session(admin).with(csrf()).contentType("application/json")
                        .content("{\"username\":\"pwuser\",\"displayName\":\"Password User\",\"role\":\"VIEWER\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());

        MockHttpSession s = login("pwuser");
        mvc.perform(get("/api/auth/me").session(s)).andExpect(jsonPath("$.localPassword").value(true));

        changePassword(s, "wrong-current", "Brand-New-Pass-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Current password is incorrect"));
        changePassword(s, PASSWORD, "short").andExpect(status().isBadRequest());
        changePassword(s, PASSWORD, PASSWORD).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/password").session(s).contentType("application/json")   // no CSRF token
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"Brand-New-Pass-1\"}"))
                .andExpect(status().isForbidden());

        changePassword(s, PASSWORD, "Brand-New-Pass-1").andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"pwuser\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"pwuser\",\"password\":\"Brand-New-Pass-1\"}"))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions changePassword(MockHttpSession s, String current, String next) throws Exception {
        return mvc.perform(post("/api/auth/password").session(s).with(csrf()).contentType("application/json")
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
    }

    @Test
    void signInWorksFromLocalhostAnd127ButNotOtherSites() throws Exception {
        for (String origin : new String[]{"http://localhost:5173", "http://127.0.0.1:5173"}) {
            mvc.perform(post("/api/auth/login").header("Origin", origin).with(csrf()).contentType("application/json")
                            .content("{\"username\":\"viewer\",\"password\":\"" + PASSWORD + "\"}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/auth/login").header("Origin", "http://evil.example").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"viewer\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void periodsLongerThanOneYearAreRefused() throws Exception {
        MockHttpSession viewer = login("viewer");
        // 2024 is a leap year: 366 days is allowed, 367 is not
        mvc.perform(get("/api/dashboard").session(viewer).param("from", "2024-01-01").param("to", "2024-12-31"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/dashboard").session(viewer).param("from", "2024-01-01").param("to", "2025-01-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("one year or less")));
        mvc.perform(get("/api/dashboard").session(viewer).param("from", "1900-01-01").param("to", "2099-12-31"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/reports/MONTHLY_REJECTION/preview").session(viewer).param("from", "2023-01-01").param("to", "2024-12-31"))
                .andExpect(status().isBadRequest());

        MockHttpSession officer = login("officer");
        mvc.perform(post("/api/reports/WEEKLY_FOUNDRY/generate").session(officer).with(csrf())
                        .param("from", "2020-01-01").param("to", "2024-12-31"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void defaultModeIsLocal() throws Exception {
        mvc.perform(get("/api/auth/mode")).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("local"));
    }

    private MockHttpSession login(String username) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    private long generate(MockHttpSession s, String from, String to, String part) throws Exception {
        MockHttpServletRequestBuilder req = post("/api/reports/WEEKLY_FOUNDRY/generate").session(s).with(csrf())
                .param("from", from).param("to", to);
        if (part != null) req.param("part", part);
        String body = mvc.perform(req).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private org.springframework.test.web.servlet.ResultActions signOff(MockHttpSession s, long id, boolean approve) throws Exception {
        return mvc.perform(put("/api/reports/runs/" + id + "/sign-off").session(s).with(csrf())
                .contentType("application/json").content("{\"remarks\":\"checked\",\"approve\":" + approve + "}"));
    }

    private long userId(MockHttpSession admin, String username) throws Exception {
        JsonNode users = json.readTree(mvc.perform(get("/api/users").session(admin)).andReturn().getResponse().getContentAsString());
        for (JsonNode u : users) if (u.get("username").asText().equals(username)) return u.get("id").asLong();
        throw new AssertionError("no user " + username);
    }

    private static MockMultipartFile csvFile(String date) {
        String csv = "date,shift,dept_code,part_no,machine_code,work_order,planned_qty,produced_qty,poured_weight_kg\n"
                + date + ",A,FDY,CB-1101,,WO-" + date + ",100,90,2000\n";
        return new MockMultipartFile("file", "p.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
    }
}
