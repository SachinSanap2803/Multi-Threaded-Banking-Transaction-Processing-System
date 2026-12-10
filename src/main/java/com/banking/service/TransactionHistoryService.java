package com.banking.service;

import com.banking.repository.TransactionHistoryRepository;
import com.banking.repository.TransactionHistoryRepository.HistoryEntry;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.List;

@Service
public class TransactionHistoryService {

    private final TransactionHistoryRepository repository;

    public TransactionHistoryService(TransactionHistoryRepository repository) {
        this.repository = repository;
    }

    public List<HistoryEntry> getRecentTransactions(int customerId) throws SQLException {
        return repository.findRecentByCustomerId(customerId);
    }
}