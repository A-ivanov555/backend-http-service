package app.service;

import app.dto.AccountResponse;
import app.dto.RegistrationRequest;
import app.exception.InvalidOperationException;
import app.exception.NotFoundException;
import app.model.Account;
import app.repository.AccountRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountServiceTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final AccountService service = new AccountService(accounts, encoder, entityManager);

    @Test
    void shouldRegisterRegularUserWithLowercaseLoginAndEncodedPassword() {
        String password = UUID.randomUUID().toString();
        when(encoder.encode(password)).thenReturn("encoded");

        var request = new RegistrationRequest("Alice", password);
        assertFalse(request.toString().contains(password));
        AccountResponse response = service.register(request);

        verify(accounts).existsById("alice");
        verify(encoder).encode(password);
        var saved = ArgumentCaptor.forClass(Account.class);
        verify(entityManager).persist(saved.capture());
        Account user = saved.getValue();
        assertEquals("alice", user.getUsername());
        assertEquals("encoded", user.getPasswordHash());
        assertEquals(Account.Role.USER, user.getRole());
        assertTrue(user.isEnabled());
        assertEquals(new AccountResponse("alice", Account.Role.USER, true), response);
        assertFalse(response.toString().contains(password));
        assertFalse(response.toString().contains(user.getPasswordHash()));
    }

    @Test
    void shouldRejectDuplicateLoginRegardlessOfCaseBeforePersisting() {
        when(accounts.existsById("alice")).thenReturn(true);

        for (String login : List.of("alice", "ALIce")) {
            var request = new RegistrationRequest(login, UUID.randomUUID().toString());
            assertThrows(InvalidOperationException.class, () -> service.register(request));
        }
        verifyNoInteractions(encoder, entityManager);
    }

    @Test
    void shouldListAccountsWithoutPasswordHashes() {
        Account alice = new Account("alice", "first-hash");
        Account bob = new Account("bob", "second-hash");
        bob.setEnabled(false);
        when(accounts.findAll()).thenReturn(List.of(alice, bob));

        List<AccountResponse> result = service.list();

        assertEquals(List.of(
                new AccountResponse("alice", Account.Role.USER, true),
                new AccountResponse("bob", Account.Role.USER, false)
        ), result);
        assertFalse(result.toString().contains(alice.getPasswordHash()));
        assertFalse(result.toString().contains(bob.getPasswordHash()));
    }

    @Test
    void shouldBlockAndUnblockUserWithoutChangingCredentials() {
        Account user = new Account("alice", "original-hash");
        when(accounts.findById("alice")).thenReturn(Optional.of(user));

        assertFalse(service.setEnabled("Alice", false).enabled());
        assertFalse(user.isEnabled());
        assertTrue(service.setEnabled("alice", true).enabled());
        assertTrue(user.isEnabled());
        assertEquals("original-hash", user.getPasswordHash());
        assertEquals(Account.Role.USER, user.getRole());
    }

    @Test
    void shouldRejectUnknownUser() {
        when(accounts.findById("missing")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service.setEnabled("missing", false));
        verify(accounts).findById("missing");
        verifyNoMoreInteractions(accounts, entityManager);
    }

    @Test
    void shouldLeaveAdministratorEnabled() {
        Account admin = mock(Account.class);
        when(admin.getRole()).thenReturn(Account.Role.ADMIN);
        when(accounts.findById("admin")).thenReturn(Optional.of(admin));

        assertThrows(InvalidOperationException.class, () -> service.setEnabled("ADMIN", false));
        verify(admin, never()).setEnabled(anyBoolean());
        verifyNoInteractions(entityManager);
    }
}
