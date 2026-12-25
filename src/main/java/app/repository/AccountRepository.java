package app.repository;

import app.model.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface AccountRepository extends JpaRepository<Account, String> {

    @Transactional
    @Modifying
    @Query("""
            update Account a set a.passwordHash = :hash, a.enabled = true
            where a.username = 'admin' and a.passwordHash is null
            """)
    void initializeAdmin(String hash);
}
