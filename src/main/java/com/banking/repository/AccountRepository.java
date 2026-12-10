package com.banking.repository;

import com.banking.DatabaseConnection;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Repository
public class AccountRepository {

    public record AccountSummary(int accountId, BigDecimal balance, String status) {
    }

    public List<AccountSummary> findByCustomerId(int customerId) throws SQLException {
        String sql = """
                SELECT account_id, balance, status
                FROM account
                WHERE customer_id = ?
                ORDER BY account_id
                """;

        List<AccountSummary> accounts = new ArrayList<>();

        try (Connection connection = DatabaseConnection.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, customerId);

            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    accounts.add(new AccountSummary(
                            rows.getInt("account_id"),
                            rows.getBigDecimal("balance"),
                            rows.getString("status")
                    ));
                }
            }
        }

        return accounts;
    }
}