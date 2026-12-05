package com.taskflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PostgresMigrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("taskflow_test").withUsername("taskflow").withPassword("taskflow");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired JdbcTemplate jdbc;

    @Test
    void migrationsCreateOwnershipAndIdempotencyConstraints() {
        Integer users = jdbc.queryForObject("select count(*) from information_schema.columns where table_name='app_users' and column_name='id'", Integer.class);
        Integer uniqueMessageKey = jdbc.queryForObject("select count(*) from information_schema.table_constraints where table_name='processed_emails' and constraint_type='UNIQUE'", Integer.class);
        assertTrue(users != null && users > 0);
        assertTrue(uniqueMessageKey != null && uniqueMessageKey > 0);
    }
}
