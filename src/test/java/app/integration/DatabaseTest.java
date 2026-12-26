package app.integration;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class DatabaseTest {

    static final String ADMIN_PASSWORD = UUID.randomUUID().toString();
    private static final String SCHEMA = "test_" + UUID.randomUUID().toString().replace("-", "");

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("ADMIN_PASSWORD", () -> ADMIN_PASSWORD);
        registry.add("spring.flyway.schemas", () -> SCHEMA);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        registry.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:"
                + Integer.parseInt(System.getenv().getOrDefault("TEST_DB_PORT", "5432"))
                + "/vehicle_rental_test?currentSchema=" + SCHEMA);
    }

    private static void verifyTestDatabase(JdbcTemplate jdbcTemplate) {
        assertEquals("127.0.0.1", jdbcTemplate.queryForObject("SELECT host(inet_server_addr())", String.class));
        assertEquals("vehicle_rental_test", jdbcTemplate.queryForObject("SELECT current_database()", String.class));
        assertEquals(SCHEMA, jdbcTemplate.queryForObject("SELECT current_schema()", String.class));
    }

    @AfterAll
    static void dropTemporarySchema(@Autowired JdbcTemplate jdbcTemplate) {
        verifyTestDatabase(jdbcTemplate);
        jdbcTemplate.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
    }

    @BeforeEach
    void clearTestData() {
        verifyTestDatabase(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM vehicles");
        jdbcTemplate.update("DELETE FROM customers");
        jdbcTemplate.update("DELETE FROM accounts WHERE role = 'USER'");
    }
}
