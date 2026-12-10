package com.banking.repository;

import com.banking.DatabaseConnection;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Repository
public class TransactionHistoryRepository {

    public record HistoryEntry(
            String transactionId,
            String type,
            Integer sourceAccountId,
            Integer destinationAccountId,
            BigDecimal amount,
            String status,
            String reason,
            Instant createdAt
    ) {}

    public List<HistoryEntry> findRecentByCustomerId(int customerId) throws SQLException {
        String sql = """
                SELECT t.transaction_id, t.transaction_type,
                       t.source_account_id, t.destination_account_id,
                       t.amount, t.status, t.outcome_reason, t.created_at
                FROM bank_transaction AS t
                WHERE EXISTS (
                    SELECT 1
                    FROM account AS a
                    WHERE a.customer_id = ?
                      AND a.account_id IN (t.source_account_id, t.destination_account_id)
                )
                ORDER BY t.created_at DESC, t.transaction_id DESC
                LIMIT 20
                """;

        List<HistoryEntry> history = new ArrayList<>();

        try (Connection connection = DatabaseConnection.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, customerId);

            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    history.add(new HistoryEntry(
                            rows.getString("transaction_id"),
                            rows.getString("transaction_type"),
                            rows.getObject("source_account_id", Integer.class),
                            rows.getObject("destination_account_id", Integer.class),
                            rows.getBigDecimal("amount"),
                            rows.getString("status"),
                            rows.getString("outcome_reason"),
                            rows.getTimestamp("created_at").toInstant()
                    ));
                }
            }
        }

        return history;
    }
}