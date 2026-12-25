
package app.integration;

import app.model.Car;
import app.model.Customer;
import app.repository.VehicleRepository;
import app.service.RentalService;
import org.junit.jupiter.api.BeforeEach;
import app.security.CurrentUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import java.util.List;
import app.model.Vehicle;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class RentalPersistenceIntegrationTest {

    @MockitoBean
    private CurrentUser currentUser;

    @Autowired
    private RentalService rentalService;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void setUp() {
        when(currentUser.username()).thenReturn("admin");
        when(currentUser.isAdmin()).thenReturn(true);
        String database = jdbcTemplate.queryForObject(
                "SELECT current_database()", String.class
        );

        assertEquals("vehicle_rental_test", database);

        jdbcTemplate.update("DELETE FROM vehicles");
        jdbcTemplate.update("DELETE FROM customers");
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

}
