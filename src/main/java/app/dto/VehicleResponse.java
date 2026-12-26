package app.dto;

import app.model.Customer;
import app.model.Vehicle;

public record VehicleResponse(int id, String type, String model, double pricePerHour,
                              boolean available, Customer currentRenter) {

    public static VehicleResponse from(Vehicle vehicle, Customer visibleRenter) {
        return new VehicleResponse(vehicle.getId(), vehicle.getType(), vehicle.getModel(),
                vehicle.getPricePerHour(), vehicle.isAvailable(), visibleRenter);
    }
}
