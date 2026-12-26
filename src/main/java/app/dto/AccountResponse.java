package app.dto;

import app.model.Account;

public record AccountResponse(String username, Account.Role role, boolean enabled) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getUsername(), account.getRole(), account.isEnabled());
    }
}
