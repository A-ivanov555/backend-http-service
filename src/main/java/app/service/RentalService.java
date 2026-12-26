package app.service;

import app.exception.InvalidOperationException;
import app.exception.NotFoundException;
import app.model.Customer;
import app.model.Vehicle;
import app.repository.CustomerRepository;
import app.repository.VehicleRepository;
import app.security.CurrentUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;

@Service
public class RentalService {

    private final VehicleRepository vehicleRepository;
    private final CustomerRepository customerRepository;
    private final CurrentUser currentUser;

    public RentalService(
            VehicleRepository vehicleRepository,
            CustomerRepository customerRepository,
            CurrentUser currentUser
    ) {
        this.vehicleRepository = vehicleRepository;
        this.customerRepository = customerRepository;
        this.currentUser = currentUser;
    }

    private void requireAdmin() {
        if (!currentUser.isAdmin()) {
            throw new AccessDeniedException("Управление транспортом доступно администратору");
        }
    }

    private boolean canAccess(Customer customer) {
        return currentUser.isAdmin() || customer.belongsTo(currentUser.username());
    }

    public Customer visibleRenter(Vehicle vehicle) {
        Customer renter = vehicle.getCurrentRenter();
        return renter != null && canAccess(renter) ? renter : null;
    }

    // Транспорт
    @Transactional
    public void addVehicle(Vehicle vehicle) {
        requireAdmin();
        if (vehicle == null) {
            throw new IllegalArgumentException("Транспорт не указан");
        }

        validateVehicleDetails(
                vehicle.getId(),
                vehicle.getModel(),
                vehicle.getPricePerHour()
        );

        if (vehicleRepository.existsById(vehicle.getId())) {
            throw new InvalidOperationException(
                    "Транспорт с таким id уже существует"
            );
        }

        vehicleRepository.save(vehicle);
    }

    public Vehicle getVehicle(int id) {
        validateId(id);

        return vehicleRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Транспорт не найден"));
    }

    public ArrayList<Vehicle> getVehicles(Boolean available, String type) {
        if (type != null
                && !type.equalsIgnoreCase("car")
                && !type.equalsIgnoreCase("scooter")) {
            throw new IllegalArgumentException(
                    "Неизвестный тип транспорта"
            );
        }

        ArrayList<Vehicle> result = new ArrayList<>();

        for (Vehicle vehicle : vehicleRepository.findAll()) {
            if (available != null
                    && vehicle.isAvailable() != available) {
                continue;
            }

            if (type != null
                    && !vehicle.getType().equalsIgnoreCase(type)) {
                continue;
            }

            result.add(vehicle);
        }

        return result;
    }

    @Transactional
    public Vehicle updateVehicle(
            int id,
            String model,
            double pricePerHour
    ) {
        requireAdmin();
        Vehicle vehicle = getVehicle(id);
        validateVehicleDetails(id, model, pricePerHour);

        vehicle.updateDetails(model, pricePerHour);
        return vehicle;
    }

    @Transactional
    public void deleteVehicle(int id) {
        requireAdmin();
        Vehicle vehicle = getVehicle(id);

        if (!vehicle.isAvailable()) {
            throw new InvalidOperationException(
                    "Нельзя удалить арендованный транспорт"
            );
        }

        vehicleRepository.deleteById(id);
    }

    // Клиенты
    @Transactional
    public void addCustomer(Customer customer) {
        if (customer == null) {
            throw new IllegalArgumentException("Клиент не указан");
        }

        validateCustomerDetails(
                customer.getId(),
                customer.getName(),
                customer.getAge()
        );

        if (customerRepository.existsById(customer.getId())) {
            throw new InvalidOperationException(
                    "Клиент с таким id уже существует"
            );
        }

        customer.assignOwner(currentUser.username());
        customerRepository.save(customer);
    }

    public Customer getCustomer(int id) {
        validateId(id);

        return customerRepository.findById(id)
                .filter(this::canAccess)
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));
    }

    public ArrayList<Customer> getCustomers() {
        return new ArrayList<>(currentUser.isAdmin()
                ? customerRepository.findAll()
                : customerRepository.findAllByOwnerUsername(currentUser.username()));
    }

    @Transactional
    public Customer updateCustomer(int id, String name, int age) {
        Customer customer = getCustomer(id);
        validateCustomerDetails(id, name, age);

        Customer updatedCustomer = new Customer(id, name, age);

        for (Vehicle vehicle : vehicleRepository.findByCurrentRenter_Id(id)) {
            if (!vehicle.canRent(updatedCustomer)) {
                throw new InvalidOperationException(
                        "Новый возраст не позволяет продолжить аренду"
                );
            }
        }

        customer.updateDetails(name, age);
        return customer;
    }

    @Transactional
    public void deleteCustomer(int id) {
        getCustomer(id);

        if (vehicleRepository.existsByCurrentRenter_Id(id)) {
            throw new InvalidOperationException(
                    "Нельзя удалить клиента с активной арендой"
            );
        }

        customerRepository.deleteById(id);
    }

    // Аренда и возврат

    @Transactional
    public Vehicle rentVehicle(int vehicleId, int customerId) {
        Vehicle vehicle = getVehicle(vehicleId);
        validateId(customerId);
        // Аренды разного транспорта одним клиентом последовательно обновляют его счётчик.
        Customer customer = customerRepository.findLockedById(customerId)
                .filter(this::canAccess)
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));

        if (!vehicle.isAvailable()) {
            throw new InvalidOperationException(
                    "Транспорт уже арендован"
            );
        }

        if (!vehicle.canRent(customer)) {
            throw new InvalidOperationException(
                    "Возраст клиента не подходит для аренды"
            );
        }

        vehicle.rentTo(customer);
        customer.incrementRentalCount();
        return vehicle;
    }

    @Transactional
    public Vehicle returnVehicle(int vehicleId) {
        Vehicle vehicle = getVehicle(vehicleId);

        if (vehicle.isAvailable()) {
            throw new InvalidOperationException(
                    "Транспорт уже свободен"
            );
        }

        if (!canAccess(vehicle.getCurrentRenter())) {
            throw new AccessDeniedException("Нельзя завершить чужую аренду");
        }
        vehicle.returnVehicle();
        return vehicle;
    }

    public double getRentalPrice(int vehicleId, int hours) {
        Vehicle vehicle = getVehicle(vehicleId);

        if (hours <= 0) {
            throw new IllegalArgumentException(
                    "Количество часов должно быть положительным"
            );
        }

        double totalPrice = vehicle.getPrice(hours);
        if (!Double.isFinite(totalPrice)) {
            throw new IllegalArgumentException("Стоимость аренды выходит за допустимый диапазон");
        }
        return totalPrice;
    }

    // Проверка входных данных

    private void validateId(int id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "id должен быть положительным"
            );
        }
    }

    private void validateText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Заполните поле «" + field + "»");
        }
        if (value.length() > 255) {
            throw new IllegalArgumentException(field + " не может содержать больше 255 символов");
        }
        if (value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(field + " содержит недопустимый нулевой символ");
        }
    }

    private void validateVehicleDetails(
            int id,
            String model,
            double pricePerHour
    ) {
        validateId(id);

        validateText(model, "Модель транспорта");

        if (!Double.isFinite(pricePerHour) || pricePerHour <= 0) {
            throw new IllegalArgumentException(
                    "Стоимость часа должна быть положительным числом"
            );
        }
    }

    private void validateCustomerDetails(
            int id,
            String name,
            int age
    ) {
        validateId(id);

        validateText(name, "Имя клиента");

        if (age < 0) {
            throw new IllegalArgumentException(
                    "Возраст не может быть отрицательным"
            );
        }
    }
}
