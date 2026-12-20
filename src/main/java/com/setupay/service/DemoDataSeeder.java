package com.setupay.service;

import com.setupay.repository.AccountRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Seeds demo accounts on first start so the dashboard works immediately.
 */
@Component
public class DemoDataSeeder implements CommandLineRunner {

    private final AccountRepository accountRepository;
    private final AccountService accountService;

    public DemoDataSeeder(AccountRepository accountRepository, AccountService accountService) {
        this.accountRepository = accountRepository;
        this.accountService = accountService;
    }

    @Override
    public void run(String... args) {
        if (accountRepository.count() == 0) {
            accountService.createAccount("alice@setupay", "Alice Sharma", new BigDecimal("5000.00"));
            accountService.createAccount("bob@setupay", "Bob Verma", new BigDecimal("3000.00"));
            accountService.createAccount("carol@setupay", "Carol Iyer", new BigDecimal("2000.00"));
            accountService.createAccount("dave@setupay", "Dave Khan", new BigDecimal("1500.00"));
        }
    }
}
