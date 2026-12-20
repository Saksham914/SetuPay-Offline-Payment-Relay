package com.setupay.repository;

import com.setupay.domain.Account;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByVpa(String vpa);

    boolean existsByVpa(String vpa);
}
