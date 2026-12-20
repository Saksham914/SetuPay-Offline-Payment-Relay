package com.setupay.service;

import com.setupay.domain.Account;
import com.setupay.repository.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.NoSuchElementException;

@Service
public class AccountService {

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public Account createAccount(String vpa, String holderName, BigDecimal openingBalance) {
        if (openingBalance == null || openingBalance.signum() < 0) {
            throw new IllegalArgumentException("Opening balance cannot be negative");
        }
        if (accountRepository.existsByVpa(vpa)) {
            throw new IllegalArgumentException("An account with VPA " + vpa + " already exists");
        }
        return accountRepository.save(new Account(vpa, holderName, openingBalance));
    }

    public Account getAccount(String vpa) {
        return accountRepository.findByVpa(vpa)
                .orElseThrow(() -> new NoSuchElementException("No account with VPA " + vpa));
    }

    public List<Account> listAccounts() {
        return accountRepository.findAll();
    }
}
