package com.taskflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
class TaskflowApiIntegrationTest {
    @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("taskflow_api_test").withUsername("taskflow").withPassword("taskflow");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    record Client(MockHttpSession session, Cookie csrfCookie, String csrfHeader) {}
    private Client client() throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult r = mvc.perform(get("/api/v1/auth/csrf").session(session)).andExpect(status().isOk()).andReturn();
        JsonNode body = json.readTree(r.getResponse().getContentAsString());
        Cookie cookie = r.getResponse().getCookie("XSRF-TOKEN");
        return new Client(session, cookie, body.path("token").asText());
    }
    private MvcResult register(Client c, String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").session(c.session()).cookie(c.csrfCookie())
                .header("X-XSRF-TOKEN", c.csrfHeader()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\""+email+"\",\"password\":\"taskflow123\"}"))
                .andExpect(status().isOk()).andReturn();
    }

    @Test
    void taskOwnershipDemoIdempotencyDuplicateFlagAndOneTimeApprovalWorkTogether() throws Exception {
        String nonce = java.util.UUID.randomUUID().toString().substring(0, 8);
        Client owner = client();
        register(owner, "owner-"+nonce+"@test.local");
        MvcResult created = mvc.perform(post("/api/v1/tasks").session(owner.session()).cookie(owner.csrfCookie())
                .header("X-XSRF-TOKEN", owner.csrfHeader()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Send the project handoff notes\",\"status\":\"TODO\",\"priority\":\"HIGH\"}"))
                .andExpect(status().isOk()).andReturn();
        String taskId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        Client other = client();
        register(other, "other-"+nonce+"@test.local");
        mvc.perform(get("/api/v1/tasks/"+taskId).session(other.session())).andExpect(status().isNotFound());

        String sync = mvc.perform(post("/api/v1/integrations/gmail/sync").session(owner.session())
                .cookie(owner.csrfCookie()).header("X-XSRF-TOKEN", owner.csrfHeader()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(3, json.readTree(sync).path("processed").asInt());
        String repeated = mvc.perform(post("/api/v1/integrations/gmail/sync").session(owner.session())
                .cookie(owner.csrfCookie()).header("X-XSRF-TOKEN", owner.csrfHeader()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(0, json.readTree(repeated).path("processed").asInt());

        JsonNode suggestions = json.readTree(mvc.perform(get("/api/v1/suggestions").session(owner.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertEquals(3, suggestions.size());
        JsonNode duplicate = null, approve = null, reject = null;
        for (JsonNode item : suggestions) {
            if (item.path("title").asText().equals("Send the project handoff notes")) duplicate = item;
            if (item.path("title").asText().equals("Review the updated dashboard designs")) approve = item;
            if (item.path("title").asText().equals("Confirm the handoff meeting time")) reject = item;
        }
        assertNotNull(duplicate);assertTrue(duplicate.path("possible_duplicate").asBoolean());
        assertNotNull(approve);assertNotNull(reject);
        String approveUrl="/api/v1/suggestions/"+approve.path("id").asText()+"/approve";
        mvc.perform(post(approveUrl).session(owner.session()).cookie(owner.csrfCookie()).header("X-XSRF-TOKEN",owner.csrfHeader())).andExpect(status().isOk());
        mvc.perform(post(approveUrl).session(owner.session()).cookie(owner.csrfCookie()).header("X-XSRF-TOKEN",owner.csrfHeader())).andExpect(status().isConflict());
        String rejectUrl="/api/v1/suggestions/"+reject.path("id").asText()+"/reject";
        mvc.perform(post(rejectUrl).session(owner.session()).cookie(owner.csrfCookie()).header("X-XSRF-TOKEN",owner.csrfHeader())).andExpect(status().isOk());
        Integer tasks=jdbc.queryForObject("select count(*) from tasks where user_id=(select id from app_users where email=?)",Integer.class,"owner-"+nonce+"@test.local");
        assertEquals(2,tasks);
    }
}
