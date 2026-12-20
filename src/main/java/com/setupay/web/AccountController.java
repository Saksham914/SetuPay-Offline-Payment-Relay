package com.setupay.web;

import com.setupay.service.AccountService;
import com.setupay.web.dto.Dtos;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.AccountView createAccount(@Valid @RequestBody Dtos.CreateAccountRequest request) {
        return Dtos.AccountView.from(accountService.createAccount(
                request.vpa(), request.holderName(), request.openingBalance()));
    }

    @GetMapping
    public List<Dtos.AccountView> listAccounts() {
        return accountService.listAccounts().stream().map(Dtos.AccountView::from).toList();
    }

    @GetMapping("/{vpa}")
    public Dtos.AccountView getAccount(@PathVariable String vpa) {
        return Dtos.AccountView.from(accountService.getAccount(vpa));
    }
}
