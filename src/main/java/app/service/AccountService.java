package app.service;

import app.dto.AccountResponse;
import app.dto.RegistrationRequest;
import app.exception.InvalidOperationException;
import app.exception.NotFoundException;
import app.model.Account;
import app.repository.AccountRepository;
import jakarta.persistence.EntityManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class AccountService {

    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final EntityManager entityManager;

    public AccountService(AccountRepository accounts, PasswordEncoder encoder, EntityManager entityManager) {
        this.accounts = accounts;
        this.encoder = encoder;
        this.entityManager = entityManager;
    }

    @Transactional
    public AccountResponse register(RegistrationRequest request) {
        String username = request.username().toLowerCase(Locale.ROOT);
        if (accounts.existsById(username)) {
            throw new InvalidOperationException("Логин уже занят");
        }

        Account account = new Account(username, encoder.encode(request.password()));
        // Только INSERT. Две одновременные регистрации не должны перезаписать пароль.
        entityManager.persist(account);
        return AccountResponse.from(account);
    }

    public List<AccountResponse> list() {
        return accounts.findAll().stream().map(AccountResponse::from).toList();
    }

    @Transactional
    public AccountResponse setEnabled(String username, boolean enabled) {
        Account account = accounts.findById(username.toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("Пользователь не найден"));
        if (account.getRole() == Account.Role.ADMIN) {
            throw new InvalidOperationException("Нельзя заблокировать администратора");
        }
        account.setEnabled(enabled);
        return AccountResponse.from(account);
    }
}
