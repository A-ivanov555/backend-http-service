package app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public class CustomerRequest {

    @Positive
    public Integer id;

    @NotBlank
    @Size(max = 255)
    public String name;

    @NotNull
    @Min(0)
    public Integer age;
}
