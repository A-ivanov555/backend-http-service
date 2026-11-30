
package app.model;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

@Entity
@DiscriminatorValue("scooter")
public class Scooter extends Vehicle {

    protected Scooter() {
    }

    public Scooter(int id, String model, double pricePerHour) {
        super(id, model, pricePerHour);
    }

    @Override
    public String getType() {
        return "scooter";
    }

    @Override
    public double getPrice(int hours) {
        return getPricePerHour() * hours + 100;
    }

    @Override
    public boolean canRent(Customer customer) {
        return customer.getAge() >= 16;
    }
}
