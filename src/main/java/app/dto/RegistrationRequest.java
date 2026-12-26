package app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegistrationRequest(
        @NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{3,40}") String username,
        @NotBlank @Size(min = 8, max = 128) String password
) {
    @Override
    public String toString() {
        return "RegistrationRequest[username=" + username + ", password=***]";
    }
}
