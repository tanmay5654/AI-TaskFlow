package com.taskflow.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class OpenAiExtractionProviderTest {
    private OpenAiExtractionProvider provider(String key, RestClient client) {
        return new OpenAiExtractionProvider(key, "test-model", new ObjectMapper(), client);
    }

    @Test
    void parsesValidatedTaskFromStructuredOutput() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String response = """
                {"choices":[{"message":{"content":"{\\"tasks\\":[{\\"title\\":\\"Send report\\",\\"description\\":\\"Send final report\\",\\"dueDate\\":\\"2026-11-20\\",\\"priority\\":\\"HIGH\\"}]}"}}]}
                """;
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andExpect(header("Authorization", "Bearer secret"))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        var tasks = provider("secret", builder.build()).extract("Report", "Please send the report by Nov 20");
        assertEquals(1, tasks.size());
        assertEquals("Send report", tasks.get(0).title());
        assertEquals(LocalDate.parse("2026-11-20"), tasks.get(0).dueDate());
        server.verify();
    }

    @Test
    void returnsEmptyWhenProviderFindsNoTasks() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":"{\\"tasks\\":[]}"}}]}
                        """, MediaType.APPLICATION_JSON));
        assertTrue(provider("secret", builder.build()).extract("Thanks", "Have a nice weekend").isEmpty());
        server.verify();
    }

    @Test
    void supportsMultipleTasksAndDoesNotInventMissingDates() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":"{\\"tasks\\":[{\\"title\\":\\"Send plan\\",\\"priority\\":\\"HIGH\\"},{\\"title\\":\\"Book room\\",\\"priority\\":\\"MEDIUM\\"}]}"}}]}
                        """, MediaType.APPLICATION_JSON));
        var tasks = provider("secret", builder.build()).extract("Planning", "Send a plan and book a room.");
        assertEquals(2, tasks.size());
        assertNull(tasks.get(0).dueDate());
        assertNull(tasks.get(1).dueDate());
        server.verify();
    }

    @Test
    void rejectsInvalidProviderJson() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":"not-json"}}]}
                        """, MediaType.APPLICATION_JSON));
        assertThrows(IllegalStateException.class, () -> provider("secret", builder.build()).extract("s", "b"));
        server.verify();
    }

    @Test
    void retriesRateLimitedProviderCallsAtMostThreeTimes() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        for (int i = 0; i < 3; i++) server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThrows(IllegalStateException.class, () -> provider("secret", builder.build()).extract("s", "b"));
        server.verify();
    }

    @Test
    void doesNotCallProviderWhenKeyIsMissing() {
        assertThrows(IllegalStateException.class,
                () -> provider("", RestClient.builder().build()).extract("subject", "body"));
    }
}
