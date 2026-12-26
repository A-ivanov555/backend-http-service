package app.repository;

import app.model.Customer;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Customer> findLockedById(int id);

    List<Customer> findAllByOwnerUsername(String ownerUsername);
}
