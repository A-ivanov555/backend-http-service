
package app.repository;

import app.model.Vehicle;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VehicleRepository extends JpaRepository<Vehicle, Integer> {

    @Override
    @EntityGraph(attributePaths = "currentRenter")
    Optional<Vehicle> findById(Integer id);

    @Override
    @EntityGraph(attributePaths = "currentRenter")
    List<Vehicle> findAll();

    List<Vehicle> findByCurrentRenter_Id(int customerId);

    boolean existsByCurrentRenter_Id(int customerId);
}
