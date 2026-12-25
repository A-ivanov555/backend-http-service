package app.service;

import app.exception.InvalidOperationException;
import app.exception.NotFoundException;
import app.security.CurrentUser;
import org.springframework.security.access.AccessDeniedException;
import app.model.Car;
import app.model.Customer;
import app.model.Scooter;
import app.model.Vehicle;
import app.repository.CustomerRepository;
import app.repository.VehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class RentalServiceTest {

    private RentalService rentalService;
    private CurrentUser currentUser;

    @BeforeEach
    void setUp() {
        VehicleRepository vehicleRepository = mock(VehicleRepository.class);
        CustomerRepository customerRepository = mock(CustomerRepository.class);

        Map<Integer, Vehicle> vehicles = new HashMap<>();
        Map<Integer, Customer> customers = new HashMap<>();

        when(vehicleRepository.findById(anyInt()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        vehicles.get(invocation.getArgument(0))
                ));

        when(vehicleRepository.findAll())
                .thenAnswer(invocation -> new ArrayList<>(vehicles.values()));

        when(vehicleRepository.existsById(anyInt()))
                .thenAnswer(invocation ->
                        vehicles.containsKey(invocation.getArgument(0))
                );

        when(vehicleRepository.save(any(Vehicle.class)))
                .thenAnswer(invocation -> {
                    Vehicle vehicle = invocation.getArgument(0);
                    vehicles.put(vehicle.getId(), vehicle);
                    return vehicle;
                });

        doAnswer(invocation -> {
            vehicles.remove((Integer) invocation.getArgument(0));
            return null;
        }).when(vehicleRepository).deleteById(anyInt());

        when(vehicleRepository.findByCurrentRenter_Id(anyInt()))
                .thenAnswer(invocation -> {
                    int customerId = invocation.getArgument(0);

                    return vehicles.values().stream()
                            .filter(vehicle -> vehicle.getCurrentRenter() != null)
                            .filter(vehicle ->
                                    vehicle.getCurrentRenter().getId() == customerId)
                            .toList();
                });

        when(vehicleRepository.existsByCurrentRenter_Id(anyInt()))
                .thenAnswer(invocation -> {
                    int customerId = invocation.getArgument(0);

                    return vehicles.values().stream()
                            .anyMatch(vehicle ->
                                    vehicle.getCurrentRenter() != null
                                            && vehicle.getCurrentRenter().getId() == customerId);
                });

        when(customerRepository.findById(anyInt()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        customers.get(invocation.getArgument(0))
                ));

        when(customerRepository.findLockedById(anyInt()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        customers.get(invocation.getArgument(0))
                ));

        when(customerRepository.findAll())
                .thenAnswer(invocation -> new ArrayList<>(customers.values()));

        when(customerRepository.existsById(anyInt()))
                .thenAnswer(invocation ->
                        customers.containsKey(invocation.getArgument(0))
                );

        when(customerRepository.save(any(Customer.class)))
                .thenAnswer(invocation -> {
                    Customer customer = invocation.getArgument(0);
                    customers.put(customer.getId(), customer);
                    return customer;
                });

        doAnswer(invocation -> {
            customers.remove((Integer) invocation.getArgument(0));
            return null;
        }).when(customerRepository).deleteById(anyInt());

        currentUser = mock(CurrentUser.class);
        when(currentUser.username()).thenReturn("admin");
        when(currentUser.isAdmin()).thenReturn(true);
        rentalService = new RentalService(
                vehicleRepository,
                customerRepository,
                currentUser
        );
    }


    @Test
    void shouldCreateAndFindVehicle() {
        Car car = new Car(1, "BMW", 500);

        rentalService.addVehicle(car);

        assertSame(car, rentalService.getVehicle(1));
        assertTrue(car.isAvailable());
    }

    @Test
    void shouldRejectDuplicateVehicleId() {
        rentalService.addVehicle(new Car(1, "BMW", 500));

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.addVehicle(
                        new Scooter(1, "Ninebot", 200)
                )
        );
    }

    @Test
    void shouldRejectInvalidVehicleData() {
        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.addVehicle(
                        new Car(-1, "BMW", 500)
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.addVehicle(
                        new Car(1, " ", 500)
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.addVehicle(
                        new Car(1, "BMW", 0)
                )
        );
    }

    @Test
    void shouldUpdateVehicle() {
        rentalService.addVehicle(new Car(1, "BMW", 500));

        rentalService.updateVehicle(1, "Audi", 700);

        assertEquals("Audi", rentalService.getVehicle(1).getModel());
        assertEquals(700, rentalService.getVehicle(1).getPricePerHour());
    }

    @Test
    void shouldDeleteAvailableVehicle() {
        rentalService.addVehicle(new Car(1, "BMW", 500));

        rentalService.deleteVehicle(1);

        assertThrows(
                NotFoundException.class,
                () -> rentalService.getVehicle(1)
        );
    }

    @Test
    void shouldFilterVehicles() {
        rentalService.addVehicle(new Car(1, "BMW", 500));
        rentalService.addVehicle(new Car(2, "Audi", 600));
        rentalService.addVehicle(new Scooter(3, "Ninebot", 200));
        rentalService.addCustomer(new Customer(1, "Andrey", 19));

        rentalService.rentVehicle(1, 1);

        assertEquals(3, rentalService.getVehicles(null, null).size());
        assertEquals(2, rentalService.getVehicles(null, "car").size());
        assertEquals(1, rentalService.getVehicles(true, "car").size());
        assertEquals(1, rentalService.getVehicles(false, "car").size());
        assertEquals(1, rentalService.getVehicles(true, "scooter").size());
    }

    @Test
    void shouldRejectUnknownVehicleTypeFilter() {
        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.getVehicles(null, "plane")
        );
    }

    @Test
    void shouldCreateUpdateAndDeleteCustomer() {
        rentalService.addCustomer(new Customer(1, "Andrey", 19));

        assertEquals("Andrey", rentalService.getCustomer(1).getName());

        rentalService.updateCustomer(1, "Alex", 20);

        assertEquals("Alex", rentalService.getCustomer(1).getName());
        assertEquals(20, rentalService.getCustomer(1).getAge());

        rentalService.deleteCustomer(1);

        assertThrows(
                NotFoundException.class,
                () -> rentalService.getCustomer(1)
        );
    }

    @Test
    void shouldRejectInvalidCustomerData() {
        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.addCustomer(
                        new Customer(1, "", 19)
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.addCustomer(
                        new Customer(2, "Andrey", -1)
                )
        );
    }

    @Test
    void shouldRejectDuplicateCustomerId() {
        rentalService.addCustomer(new Customer(1, "Andrey", 19));

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.addCustomer(
                        new Customer(1, "Alex", 20)
                )
        );
    }

    @Test
    void shouldRentAndReturnVehicle() {
        Car car = new Car(1, "BMW", 500);
        Customer customer = new Customer(1, "Andrey", 19);

        rentalService.addVehicle(car);
        rentalService.addCustomer(customer);

        rentalService.rentVehicle(1, 1);

        assertFalse(car.isAvailable());
        assertSame(customer, car.getCurrentRenter());

        rentalService.returnVehicle(1);

        assertTrue(car.isAvailable());
        assertNull(car.getCurrentRenter());
    }

    @Test
    void shouldRejectRentingOccupiedVehicle() {
        rentalService.addVehicle(new Car(1, "BMW", 500));
        rentalService.addCustomer(new Customer(1, "Andrey", 19));
        rentalService.addCustomer(new Customer(2, "Alex", 20));

        rentalService.rentVehicle(1, 1);

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.rentVehicle(1, 2)
        );

        assertEquals(
                1,
                rentalService.getVehicle(1).getCurrentRenter().getId()
        );
    }

    @Test
    void shouldCheckAgeRestrictions() {
        rentalService.addVehicle(new Car(1, "BMW", 500));
        rentalService.addVehicle(new Scooter(2, "Ninebot", 200));

        rentalService.addCustomer(new Customer(1, "Teenager", 17));
        rentalService.addCustomer(new Customer(2, "Child", 15));
        rentalService.addCustomer(new Customer(3, "Adult", 18));

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.rentVehicle(1, 1)
        );

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.rentVehicle(2, 2)
        );

        rentalService.rentVehicle(1, 3);
        rentalService.rentVehicle(2, 1);

        assertFalse(rentalService.getVehicle(1).isAvailable());
        assertFalse(rentalService.getVehicle(2).isAvailable());
    }

    @Test
    void shouldRejectReturningAvailableVehicle() {
        rentalService.addVehicle(new Car(1, "BMW", 500));

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.returnVehicle(1)
        );
    }

    @Test
    void shouldProtectActiveRentalsFromDeletion() {
        rentalService.addVehicle(new Car(1, "BMW", 500));
        rentalService.addCustomer(new Customer(1, "Andrey", 19));
        rentalService.rentVehicle(1, 1);

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.deleteVehicle(1)
        );

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.deleteCustomer(1)
        );
    }

    @Test
    void shouldRejectAgeChangeThatInvalidatesRental() {
        rentalService.addVehicle(new Car(1, "BMW", 500));
        rentalService.addCustomer(new Customer(1, "Andrey", 19));
        rentalService.rentVehicle(1, 1);

        assertThrows(
                InvalidOperationException.class,
                () -> rentalService.updateCustomer(1, "Andrey", 15)
        );

        assertEquals(19, rentalService.getCustomer(1).getAge());
        assertFalse(rentalService.getVehicle(1).isAvailable());
    }

    @Test
    void shouldAllowValidAgeChangeDuringRental() {
        rentalService.addVehicle(new Scooter(1, "Ninebot", 200));
        rentalService.addCustomer(new Customer(1, "Andrey", 17));
        rentalService.rentVehicle(1, 1);

        rentalService.updateCustomer(1, "Andrey", 16);

        assertEquals(16, rentalService.getCustomer(1).getAge());
        assertFalse(rentalService.getVehicle(1).isAvailable());
    }

    @Test
    void shouldCalculateDifferentRentalPrices() {
        rentalService.addVehicle(new Car(1, "BMW", 500));
        rentalService.addVehicle(new Scooter(2, "Ninebot", 200));

        assertEquals(1000.0, rentalService.getRentalPrice(1, 2));
        assertEquals(500.0, rentalService.getRentalPrice(2, 2));
    }

    @Test
    void shouldRejectInvalidRentalDuration() {
        rentalService.addVehicle(new Car(1, "BMW", 500));

        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.getRentalPrice(1, 0)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> rentalService.getRentalPrice(1, -2)
        );
    }

    @Test
    void shouldRejectMissingResources() {
        assertThrows(
                NotFoundException.class,
                () -> rentalService.getVehicle(999)
        );

        assertThrows(
                NotFoundException.class,
                () -> rentalService.getCustomer(999)
        );

        assertThrows(
                NotFoundException.class,
                () -> rentalService.rentVehicle(999, 999)
        );
    }

    @Test
    void shouldAcceptMaximumLengthOnCreateAndUpdate() {
        String name = "Я".repeat(255);
        String model = "A".repeat(255);
        rentalService.addCustomer(new Customer(1, name, 25));
        rentalService.addVehicle(new Car(1, model, 100));

        assertEquals(name, rentalService.getCustomer(1).getName());
        assertEquals(model, rentalService.getVehicle(1).getModel());
        assertEquals(model, rentalService.updateCustomer(1, model, 26).getName());
        assertEquals(name, rentalService.updateVehicle(1, name, 200).getModel());
    }

    @Test
    void shouldRejectInvalidTextWithoutChangingResources() {
        Customer customer = new Customer(1, "Alex", 19);
        Car car = new Car(1, "BMW", 500);
        rentalService.addCustomer(customer);
        rentalService.addVehicle(car);

        for (String invalid : List.of("", "   ", "A".repeat(256), "A\0B")) {
            assertThrows(IllegalArgumentException.class,
                    () -> rentalService.addCustomer(new Customer(2, invalid, 20)));
            assertThrows(IllegalArgumentException.class,
                    () -> rentalService.addVehicle(new Car(2, invalid, 100)));
            assertThrows(IllegalArgumentException.class,
                    () -> rentalService.updateCustomer(1, invalid, 30));
            assertThrows(IllegalArgumentException.class,
                    () -> rentalService.updateVehicle(1, invalid, 200));
        }

        assertThrows(NotFoundException.class, () -> rentalService.getCustomer(2));
        assertThrows(NotFoundException.class, () -> rentalService.getVehicle(2));
        assertEquals("Alex", customer.getName());
        assertEquals(19, customer.getAge());
        assertEquals("BMW", car.getModel());
        assertEquals(500, car.getPricePerHour());
    }

    @Test
    void shouldRejectPriceOverflowForBothVehicleTypes() {
        rentalService.addVehicle(new Car(1, "BMW", 1e308));
        rentalService.addVehicle(new Scooter(2, "Ninebot", 1e308));
        for (int id : List.of(1, 2)) {
            assertEquals(1e308, rentalService.getRentalPrice(id, 1));
            assertThrows(IllegalArgumentException.class, () -> rentalService.getRentalPrice(id, 2));
        }
    }

    @Test
    void shouldRejectFleetChangesByRegularUser() {
        rentalService.addVehicle(new Car(1, "BMW", 500));
        when(currentUser.isAdmin()).thenReturn(false);
        when(currentUser.username()).thenReturn("alex");

        assertThrows(AccessDeniedException.class, () -> rentalService.addVehicle(new Car(2, "Audi", 500)));
        assertThrows(AccessDeniedException.class, () -> rentalService.updateVehicle(1, "Audi", 100));
        assertThrows(AccessDeniedException.class, () -> rentalService.deleteVehicle(1));
        assertEquals("BMW", rentalService.getVehicle(1).getModel());
        assertEquals(1, rentalService.getVehicles(null, null).size());
    }

    @Test
    void shouldHideOtherUsersAndKeepTheirRentalsUnchanged() {
        Car car = new Car(1, "BMW", 500);
        rentalService.addVehicle(car);
        when(currentUser.isAdmin()).thenReturn(false);
        when(currentUser.username()).thenReturn("alex");
        Customer customer = new Customer(1, "Alex", 18);
        rentalService.addCustomer(customer);
        rentalService.rentVehicle(1, 1);
        assertSame(customer, rentalService.visibleRenter(car));

        when(currentUser.username()).thenReturn("bob");
        assertNull(rentalService.visibleRenter(car));
        assertThrows(NotFoundException.class, () -> rentalService.getCustomer(1));
        assertThrows(NotFoundException.class, () -> rentalService.updateCustomer(1, "Bob", 25));
        assertThrows(NotFoundException.class, () -> rentalService.deleteCustomer(1));
        assertThrows(AccessDeniedException.class, () -> rentalService.returnVehicle(1));
        assertSame(customer, car.getCurrentRenter());
        assertEquals(1, customer.getRentalCount());
        assertEquals("Alex", customer.getName());
    }
}
