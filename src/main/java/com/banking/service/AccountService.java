package com.banking.service;

import com.banking.repository.AccountRepository;
import com.banking.repository.AccountRepository.AccountSummary;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.List;

@Service
public class AccountService {

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public List<AccountSummary> getAccountsForCustomer(int customerId) throws SQLException {
        return accountRepository.findByCustomerId(customerId);
    }
}