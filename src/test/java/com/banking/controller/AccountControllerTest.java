package com.banking.controller;

import com.banking.repository.AccountRepository.AccountSummary;
import com.banking.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AccountControllerTest {

    private AccountService accountService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        accountService = mock(AccountService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AccountController(accountService))
                .build();
    }

    @Test
    void returnsDemoCustomerAccountsAsJson() throws Exception {
        when(accountService.getAccountsForCustomer(1)).thenReturn(List.of(
                new AccountSummary(1001, new BigDecimal("4000.50"), "ACTIVE"),
                new AccountSummary(1002, new BigDecimal("8000.00"), "INACTIVE")
        ));

        mvc.perform(get("/api/accounts"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].accountId").value(1001))
                .andExpect(jsonPath("$[0].balance").value(4000.50))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[1].accountId").value(1002))
                .andExpect(jsonPath("$[1].balance").value(8000.00))
                .andExpect(jsonPath("$[1].status").value("INACTIVE"));

        verify(accountService).getAccountsForCustomer(1);
    }

    @Test
    void returnsEmptyArrayWhenCustomerHasNoAccounts() throws Exception {
        when(accountService.getAccountsForCustomer(1)).thenReturn(List.of());

        mvc.perform(get("/api/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }
}