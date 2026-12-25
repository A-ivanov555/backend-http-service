package app.integration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AccessApiIntegrationTest extends DatabaseTest {

    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final String ADMIN = "admin:" + ADMIN_PASSWORD;
    private static final String ALICE = "alice:" + PASSWORD;
    private static final String BOB = "bob:" + PASSWORD;
    private static final String CAR = """
            {"id":1,"type":"car","model":"BMW","pricePerHour":500}
            """;
    private static final String RENT = "{\"customerId\":1}";

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> request(String login, String method, String path, String body)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (login != null) {
            request.header("Authorization", "Basic " + Base64.getEncoder()
                    .encodeToString(login.getBytes(StandardCharsets.UTF_8)));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String check(int status, String login, String method, String path, String body) throws Exception {
        var response = request(login, method, path, body);
        assertEquals(status, response.statusCode(), method + " " + path + " " + response.body());
        return response.body();
    }

    private String registration(String name) {
        return """
                {"username":"%s","password":"%s","role":"ADMIN"}
                """.formatted(name, PASSWORD);
    }

    private void prepareRentals() throws Exception {
        check(201, null, "POST", "/register", registration("alice"));
        check(201, null, "POST", "/register", registration("bob"));
        check(201, ADMIN, "POST", "/vehicles", CAR);
        check(201, ALICE, "POST", "/customers", """
                {"id":1,"name":"PrivateAlice","age":22,"ownerUsername":"bob"}
                """);
        check(201, BOB, "POST", "/customers", """
                {"id":2,"name":"PrivateBob","age":19}
                """);
    }

    @Test
    void registrationShouldProtectPasswordsAndRoles() throws Exception {
        check(200, null, "GET", "/ping", null);
        check(401, null, "GET", "/customers", null);
        check(400, null, "POST", "/register", "null");
        check(400, null, "POST", "/register", "{\"username\":\"bob\",\"password\":\"short\"}");
        String result = check(201, null, "POST", "/register", registration("Alice"));
        assertTrue(result.contains("\"role\":\"USER\""));
        assertFalse(result.contains("password"));
        assertNotEquals(PASSWORD, jdbcTemplate.queryForObject(
                "SELECT password_hash FROM accounts WHERE username='alice'", String.class));
        check(409, null, "POST", "/register", registration("alice"));
        check(409, null, "POST", "/register", registration("ADMIN"));
        check(401, "alice:wrong", "GET", "/customers", null);
        check(403, ALICE, "GET", "/admin/users", null);
        check(403, ALICE, "POST", "/vehicles", CAR);
        assertEquals("[]", check(200, ALICE, "GET", "/vehicles", null));
        assertFalse(check(200, ADMIN, "GET", "/admin/users", null).contains("password"));
    }

    @Test
    void onlyAdminCanBlockAndUnblockUsers() throws Exception {
        prepareRentals();
        String path = "/admin/users/alice/enabled";
        check(403, BOB, "PUT", path, "{\"enabled\":false}");
        check(200, ALICE, "GET", "/customers", null);
        check(200, ADMIN, "PUT", path, "{\"enabled\":false}");
        check(401, ALICE, "POST", "/vehicles/1/rent", RENT);
        assertTrue(check(200, ADMIN, "GET", "/vehicles/1", null).contains("\"available\":true"));
        check(200, ADMIN, "PUT", path, "{\"enabled\":true}");
        check(200, ALICE, "GET", "/customers/1", null);
        check(409, ADMIN, "PUT", "/admin/users/admin/enabled", "{\"enabled\":false}");
        check(200, ADMIN, "GET", "/admin/users", null);
    }

    @Test
    void shouldHidePrivateDataAndRejectUnauthorizedChanges() throws Exception {
        prepareRentals();
        check(404, BOB, "GET", "/customers/1", null);
        check(404, BOB, "PUT", "/customers/1", "{\"name\":\"Edited\",\"age\":40}");
        check(404, BOB, "DELETE", "/customers/1", null);
        check(404, BOB, "POST", "/vehicles/1/rent", RENT);
        check(403, BOB, "DELETE", "/vehicles/1", null);
        check(403, BOB, "PUT", "/vehicles/1", "{\"model\":\"Edited\",\"pricePerHour\":1}");
        assertFalse(check(200, BOB, "GET", "/customers", null).contains("PrivateAlice"));
        assertTrue(check(200, ALICE, "GET", "/customers/1", null).contains("\"rentalCount\":0"));
        assertTrue(check(200, ALICE, "POST", "/vehicles/1/rent", RENT).contains("PrivateAlice"));
        check(403, BOB, "POST", "/vehicles/1/return", null);
        for (String path : List.of("/vehicles/1", "/vehicles?available=false")) {
            String result = check(200, BOB, "GET", path, null);
            assertFalse(result.contains("PrivateAlice"));
            assertTrue(result.contains("\"available\":false"));
            assertTrue(result.contains("\"currentRenter\":null"));
            assertTrue(result.contains("BMW"));
            assertTrue(check(200, ADMIN, "GET", path, null).contains("PrivateAlice"));
        }
        check(200, ALICE, "POST", "/vehicles/1/return", null);
    }

    private List<Integer> race(Callable<Integer> first, Callable<Integer> second) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return first.call(); });
            var b = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return second.call(); });
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS))
                    .stream().sorted().toList();
        }
    }

    @Test
    void concurrentRentalsShouldHaveOneWinner() throws Exception {
        prepareRentals();
        assertEquals(List.of(200, 409), race(
                () -> request(ALICE, "POST", "/vehicles/1/rent", RENT).statusCode(),
                () -> request(BOB, "POST", "/vehicles/1/rent", "{\"customerId\":2}").statusCode()));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT sum(rental_count) FROM customers", Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject("""
                SELECT c.rental_count FROM customers c JOIN vehicles v ON c.id = v.current_renter_id
                WHERE v.id = 1
                """, Integer.class));
    }

    @Test
    void concurrentRentalsForOneCustomerShouldKeepBothIncrements() throws Exception {
        prepareRentals();
        check(201, ADMIN, "POST", "/vehicles", CAR.replace("\"id\":1", "\"id\":2"));
        assertEquals(List.of(200, 200), race(
                () -> request(ALICE, "POST", "/vehicles/1/rent", RENT).statusCode(),
                () -> request(ALICE, "POST", "/vehicles/2/rent", RENT).statusCode()));
        assertTrue(check(200, ALICE, "GET", "/customers/1", null).contains("\"rentalCount\":2"));
    }

    @Test
    void duplicateIdShouldNotReplaceAnotherUsersCustomer() throws Exception {
        prepareRentals();
        check(409, BOB, "POST", "/customers", "{\"id\":1,\"name\":\"Edited\",\"age\":21}");
        assertTrue(check(200, ALICE, "GET", "/customers/1", null).contains("PrivateAlice"));
        check(404, BOB, "GET", "/customers/1", null);
    }

    @Test
    void concurrentRegistrationsShouldCreateOneAccount() throws Exception {
        Callable<Integer> register = () -> request(null, "POST", "/register", registration("alice")).statusCode();
        assertEquals(List.of(201, 409), race(register, register));
        check(200, ALICE, "GET", "/customers", null);
    }
}
