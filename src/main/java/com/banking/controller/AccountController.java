package com.banking.controller;

import com.banking.repository.AccountRepository.AccountSummary;
import com.banking.service.AccountService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.List;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private static final int DEMO_CUSTOMER_ID = 1;

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public List<AccountSummary> getAccounts() throws SQLException {
        return accountService.getAccountsForCustomer(DEMO_CUSTOMER_ID);
    }
}