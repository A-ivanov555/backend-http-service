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
        assertEquals(status, response.statusCode(), method + " " + path);
        return response.body();
    }

    private String registration(String name) {
        return """
                {"username":"%s","password":"%s","role":"ADMIN","enabled":false}
                """.formatted(name, PASSWORD);
    }

    private void prepareRentals() throws Exception {
        check(201, null, "POST", "/register", registration("alice"));
        check(201, null, "POST", "/register", registration("bob"));
        check(201, ADMIN, "POST", "/vehicles", CAR);
        check(201, ALICE, "POST", "/customers", """
                {"id":1,"name":"PrivateAlice","age":22,"ownerUsername":"bob","rentalCount":99}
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
        String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM accounts WHERE username='alice'", String.class);
        assertNotNull(hash);
        assertNotEquals(PASSWORD, hash);
        assertTrue(result.contains("\"enabled\":true"));
        assertFalse(result.contains(PASSWORD));
        assertFalse(result.contains(hash));
        check(409, null, "POST", "/register", registration("alice"));
        check(409, null, "POST", "/register", registration("ADMIN"));
        check(401, "alice:wrong", "GET", "/customers", null);
        check(403, ALICE, "GET", "/admin/users", null);
        check(403, ALICE, "POST", "/vehicles", CAR);
        assertEquals("[]", check(200, ALICE, "GET", "/vehicles", null));
        String users = check(200, ADMIN, "GET", "/admin/users", null);
        assertFalse(users.contains("password"));
        assertFalse(users.contains(hash));
        assertFalse(users.contains(PASSWORD));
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

    @Test
    void shouldRejectCustomerIdOnUpdateAndPreserveCustomer() throws Exception {
        prepareRentals();
        String original = check(200, ALICE, "GET", "/customers/1", null);
        for (int id : List.of(1, 2)) {
            String error = check(400, ALICE, "PUT", "/customers/1", """
                    {"id":%d,"name":"Changed","age":23}
                    """.formatted(id));
            assertTrue(error.contains("id"));
            assertEquals(original, check(200, ALICE, "GET", "/customers/1", null));
        }
    }

    @Test
    void shouldValidateCustomerAndVehicleTextBeforeWriting() throws Exception {
        String maximum = "A".repeat(255);
        String customer = """
                {"id":1,"name":"%s","age":21}
                """;
        String vehicle = """
                {"id":1,"type":"car","model":"%s","pricePerHour":200}
                """;
        String editCustomer = """
                {"name":"%s","age":30}
                """;
        String editVehicle = """
                {"model":"%s","pricePerHour":400}
                """;
        List<String> invalidValues = List.of("", "   ", maximum + "B", "A\\u0000B");
        for (String invalid : invalidValues) {
            check(400, ADMIN, "POST", "/customers", customer.formatted(invalid));
            check(400, ADMIN, "POST", "/vehicles", vehicle.formatted(invalid));
        }
        check(201, ADMIN, "POST", "/customers", customer.formatted(maximum));
        check(201, ADMIN, "POST", "/vehicles", vehicle.formatted(maximum));

        for (String invalid : invalidValues) {
            check(400, ADMIN, "PUT", "/customers/1", editCustomer.formatted(invalid));
            check(400, ADMIN, "PUT", "/vehicles/1", editVehicle.formatted(invalid));
        }
        String savedCustomer = check(200, ADMIN, "GET", "/customers/1", null);
        String savedVehicle = check(200, ADMIN, "GET", "/vehicles/1", null);
        assertTrue(savedCustomer.contains(maximum));
        assertTrue(savedCustomer.contains("\"age\":21"));
        assertTrue(savedVehicle.contains(maximum));
        assertTrue(savedVehicle.contains("\"pricePerHour\":200.0"));
        String updated = "B".repeat(255);
        check(200, ADMIN, "PUT", "/customers/1", editCustomer.formatted(updated));
        check(200, ADMIN, "PUT", "/vehicles/1", editVehicle.formatted(updated));
        assertTrue(check(200, ADMIN, "GET", "/customers/1", null).contains(updated));
        assertTrue(check(200, ADMIN, "GET", "/vehicles/1", null).contains(updated));
    }

    @Test
    void shouldRejectOverflowInsteadOfReturningInfinity() throws Exception {
        check(201, ADMIN, "POST", "/vehicles", CAR.replace("500", "1e308"));
        String error = check(400, ADMIN, "GET", "/vehicles/1/price?hours=2", null);
        assertTrue(error.contains("Стоимость аренды"));
        assertFalse(error.contains("Infinity"));
        check(200, ADMIN, "GET", "/vehicles/1/price?hours=1", null);
    }

    @Test
    void shouldIgnoreProtectedFieldsWhenEditingResources() throws Exception {
        prepareRentals();
        check(200, ALICE, "PUT", "/customers/1", """
                {"name":"Updated","age":23,"rentalCount":99,"ownerUsername":"bob","version":44}
                """);
        check(404, BOB, "GET", "/customers/1", null);
        String customer = check(200, ALICE, "GET", "/customers/1", null);
        assertTrue(customer.contains("Updated"));
        assertTrue(customer.contains("\"rentalCount\":0"));
        check(200, ADMIN, "PUT", "/vehicles/1", """
                {"model":"Car","pricePerHour":400,"currentRenter":{"id":1},"available":false}
                """);
        String vehicle = check(200, ALICE, "GET", "/vehicles/1", null);
        assertTrue(vehicle.contains("\"currentRenter\":null"));
        assertTrue(vehicle.contains("\"available\":true"));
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

    @Test
    void concurrentCreatesWithSameIdsShouldNotOverwriteResources() throws Exception {
        prepareRentals();
        String customer = """
                {"id":3,"name":"Alex","age":25}
                """;
        assertEquals(List.of(201, 409), race(
                () -> request(ALICE, "POST", "/customers", customer).statusCode(),
                () -> request(BOB, "POST", "/customers", customer).statusCode()));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM customers WHERE id = 3 AND version = 0", Integer.class));

        String vehicle = CAR.replace("\"id\":1", "\"id\":3");
        Callable<Integer> create = () -> request(ADMIN, "POST", "/vehicles", vehicle).statusCode();
        assertEquals(List.of(201, 409), race(create, create));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM vehicles WHERE id = 3 AND version = 0", Integer.class));
    }

    @Test
    void concurrentReturnsShouldReleaseVehicleOnce() throws Exception {
        prepareRentals();
        check(200, ALICE, "POST", "/vehicles/1/rent", RENT);
        Callable<Integer> release = () -> request(ALICE, "POST", "/vehicles/1/return", null).statusCode();

        assertEquals(List.of(200, 409), race(release, release));
        assertTrue(check(200, ALICE, "GET", "/vehicles/1", null).contains("\"available\":true"));
        assertTrue(check(200, ALICE, "GET", "/customers/1", null).contains("\"rentalCount\":1"));
    }

    @Test
    void concurrentAgeChangeShouldNeverLeaveAnUnderageDriver() throws Exception {
        prepareRentals();
        String update = """
                {"name":"Younger","age":15}
                """;
        assertEquals(List.of(200, 409), race(
                () -> request(ALICE, "PUT", "/customers/1", update).statusCode(),
                () -> request(ALICE, "POST", "/vehicles/1/rent", RENT).statusCode()));

        assertEquals(1, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM customers c CROSS JOIN vehicles v
                WHERE c.id = 1 AND v.id = 1 AND (
                    (c.age = 15 AND c.rental_count = 0 AND v.current_renter_id IS NULL)
                    OR (c.age = 22 AND c.rental_count = 1 AND v.current_renter_id = c.id))
                """, Integer.class));
    }

    @Test
    void concurrentDeleteAndRentalShouldKeepReferencesConsistent() throws Exception {
        prepareRentals();
        List<Integer> statuses = race(
                () -> request(ALICE, "DELETE", "/customers/1", null).statusCode(),
                () -> request(ALICE, "POST", "/vehicles/1/rent", RENT).statusCode());

        if (statuses.equals(List.of(204, 404))) {
            check(404, ALICE, "GET", "/customers/1", null);
            assertTrue(check(200, ALICE, "GET", "/vehicles/1", null).contains("\"available\":true"));
        } else {
            assertEquals(List.of(200, 409), statuses);
            assertTrue(check(200, ALICE, "GET", "/customers/1", null).contains("\"rentalCount\":1"));
            assertTrue(check(200, ALICE, "GET", "/vehicles/1", null).contains("PrivateAlice"));
        }
    }
}
