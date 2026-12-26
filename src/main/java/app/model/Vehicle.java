
package app.model;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "vehicles")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(
        name = "vehicle_type",
        discriminatorType = DiscriminatorType.STRING
)
public abstract class Vehicle {

    @Version
    private Long version;

    @Id
    private int id;

    @Column(nullable = false)
    private String model;

    @Column(name = "price_per_hour", nullable = false)
    private double pricePerHour;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "current_renter_id")
    private Customer currentRenter;

    protected Vehicle() {
    }

    public Vehicle(int id, String model, double pricePerHour) {
        this.id = id;
        this.model = model;
        this.pricePerHour = pricePerHour;
    }

    public int getId() {
        return id;
    }

    public String getModel() {
        return model;
    }

    public double getPricePerHour() {
        return pricePerHour;
    }

    public Customer getCurrentRenter() {
        return currentRenter;
    }

    public boolean isAvailable() {
        return currentRenter == null;
    }

    public void rentTo(Customer customer) {
        currentRenter = customer;
    }

    public void returnVehicle() {
        currentRenter = null;
    }

    public void updateDetails(String model, double pricePerHour) {
        this.model = model;
        this.pricePerHour = pricePerHour;
    }

    public abstract String getType();

    public abstract double getPrice(int hours);

    public abstract boolean canRent(Customer customer);
}
