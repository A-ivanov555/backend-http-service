package app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public class VehicleRequest {

    @Positive
    public Integer id;

    @Pattern(regexp = "(?i)(car|scooter)")
    public String type;

    @NotBlank
    @Size(max = 255)
    public String model;

    @NotNull
    @Positive
    public Double pricePerHour;
}
