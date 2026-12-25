package app.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "customers")
public class Customer {

    @Version
    private Long version;

    @Id
    private int id;

    @Column(name = "owner_username", nullable = false, updatable = false)
    private String ownerUsername;

    private String name;
    private int age;

    @Column(name = "rental_count", nullable = false)
    private int rentalCount;

    protected Customer() {
    }

    public Customer(int id, String name, int age) {
        this.id = id;
        this.name = name;
        this.age = age;
        this.rentalCount = 0;
    }

    public void assignOwner(String username) {
        if (ownerUsername != null) {
            throw new IllegalStateException("Владелец уже назначен");
        }
        ownerUsername = username;
    }

    public boolean belongsTo(String username) {
        return username.equals(ownerUsername);
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getAge() {
        return age;
    }

    public int getRentalCount() {
        return rentalCount;
    }

    public void incrementRentalCount() {
        rentalCount++;
    }

    public void updateDetails(String name, int age) {
        this.name = name;
        this.age = age;
    }
}
