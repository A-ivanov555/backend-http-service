package app.controller;

import app.dto.AccountResponse;
import app.dto.RegistrationRequest;
import app.service.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class AccountController {

    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse register(@Valid @RequestBody RegistrationRequest request) {
        return accounts.register(request);
    }

    @GetMapping("/admin/users")
    public List<AccountResponse> users() {
        return accounts.list();
    }

    public record StatusRequest(@NotNull Boolean enabled) {
    }

    @PutMapping("/admin/users/{username}/enabled")
    public AccountResponse setEnabled(@PathVariable String username,
                                      @Valid @RequestBody StatusRequest request) {
        return accounts.setEnabled(username, request.enabled());
    }
}
