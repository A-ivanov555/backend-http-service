package app.integration;

import app.model.Car;
import app.model.Customer;
import app.model.Vehicle;
import app.repository.VehicleRepository;
import app.service.RentalService;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RentalPersistenceIntegrationTest extends DatabaseTest {

    @Autowired
    private RentalService rentalService;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void authenticateAdmin() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldPersistRelatedEntities() {
        rentalService.addCustomer(new Customer(1, "Andrey", 19));
        vehicleRepository.save(new Car(1, "BMW", 500));

        rentalService.rentVehicle(1, 1);

        Integer renterId = jdbcTemplate.queryForObject(
                "SELECT current_renter_id FROM vehicles WHERE id = 1",
                Integer.class
        );

        Integer rentalCount = jdbcTemplate.queryForObject(
                "SELECT rental_count FROM customers WHERE id = 1",
                Integer.class
        );

        assertEquals(1, renterId);
        assertEquals(1, rentalCount);
    }

    @Test
    void shouldRollbackBothChangesOnDatabaseError() {
        rentalService.addCustomer(new Customer(2, "Alex", 20));
        vehicleRepository.save(new Car(2, "Audi", 400));

        jdbcTemplate.update(
                "UPDATE customers SET rental_count = ? WHERE id = 2",
                Integer.MAX_VALUE
        );

        assertThrows(
                RuntimeException.class,
                () -> rentalService.rentVehicle(2, 2)
        );

        Integer renterId = jdbcTemplate.queryForObject(
                "SELECT current_renter_id FROM vehicles WHERE id = 2",
                Integer.class
        );

        Integer rentalCount = jdbcTemplate.queryForObject(
                "SELECT rental_count FROM customers WHERE id = 2",
                Integer.class
        );

        assertNull(renterId);
        assertEquals(Integer.MAX_VALUE, rentalCount);
    }

    @Test
    void shouldLoadVehiclesWithRentersWithoutNPlusOne() {
        int vehicleCount = 40;

        for (int i = 1; i <= vehicleCount; i++) {
            jdbcTemplate.update(
                    "INSERT INTO customers (id, name, age, rental_count, owner_username) VALUES (?, ?, ?, ?, 'admin')",
                    i, "Customer " + i, 20, 0
            );

            jdbcTemplate.update(
                    """
                    INSERT INTO vehicles
                        (id, vehicle_type, model, price_per_hour, current_renter_id)
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    i, "car", "Car " + i, 500.0, i
            );
        }

        SessionFactory sessionFactory =
                entityManagerFactory.unwrap(SessionFactory.class);

        Statistics statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        List<Vehicle> vehicles = vehicleRepository.findAll();

        assertEquals(vehicleCount, vehicles.size());

        for (Vehicle vehicle : vehicles) {
            assertNotNull(vehicle.getCurrentRenter());
            assertNotNull(vehicle.getCurrentRenter().getName());
        }

        assertEquals(
                1,
                statistics.getPrepareStatementCount(),
                "Список транспорта и арендаторы должны загружаться одним SQL-запросом"
        );
    }

    @Test
    void shouldKeepExistingRentalsWhenUpgradingFromV2() {
        String schema = "upgrade_" + UUID.randomUUID().toString().replace("-", "");
        jdbcTemplate.execute("CREATE SCHEMA " + schema);
        try {
            var config = Flyway.configure().dataSource(jdbcTemplate.getDataSource())
                    .schemas(schema).defaultSchema(schema);
            config.target("2").load().migrate();
            jdbcTemplate.update("INSERT INTO " + schema + ".customers (id, name, age, rental_count) "
                    + "VALUES (10, 'Legacy', 25, 7)");
            jdbcTemplate.update("INSERT INTO " + schema + ".vehicles "
                    + "(id, vehicle_type, model, price_per_hour, current_renter_id) "
                    + "VALUES (20, 'car', 'BMW', 500, 10)");

            config.target("latest").load().migrate();

            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM %1$s.vehicles v
                    JOIN %1$s.customers c ON v.current_renter_id = c.id
                    JOIN %1$s.accounts a ON c.owner_username = a.username
                    WHERE v.id = 20 AND c.id = 10 AND c.name = 'Legacy' AND c.rental_count = 7
                      AND a.username = 'admin' AND a.role = 'ADMIN'
                    """.formatted(schema), Integer.class));
        } finally {
            jdbcTemplate.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }
}
