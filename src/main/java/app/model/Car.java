
package app.model;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

@Entity
@DiscriminatorValue("car")
public class Car extends Vehicle {

    protected Car() {
    }

    public Car(int id, String model, double pricePerHour) {
        super(id, model, pricePerHour);
    }

    @Override
    public String getType() {
        return "car";
    }

    @Override
    public double getPrice(int hours) {
        return getPricePerHour() * hours;
    }

    @Override
    public boolean canRent(Customer customer) {
        return customer.getAge() >= 18;
    }
}
