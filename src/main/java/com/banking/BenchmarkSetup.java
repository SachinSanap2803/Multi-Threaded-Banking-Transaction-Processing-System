package com.banking;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class BenchmarkSetup {

    private static final String DATABASE_NAME = "banking_transaction_benchmark";
    private static final BigDecimal OPENING_BALANCE = new BigDecimal("10000.00");

    public static List<Integer> verifyStartingState() throws SQLException {
        try (Connection connection = DatabaseConnection.open()) {
            if (!DATABASE_NAME.equals(connection.getCatalog())) {
                throw new IllegalStateException(
                        "Select banking_transaction_benchmark using the benchmark VM option.");
            }

            List<Integer> accountIds = new ArrayList<>();
            String accountSql = """
                    SELECT account_id, balance, status
                    FROM account
                    WHERE account_id BETWEEN 2001 AND 2100
                    ORDER BY account_id
                    """;

            try (PreparedStatement statement = connection.prepareStatement(accountSql);
                 ResultSet rows = statement.executeQuery()) {

                while (rows.next()) {
                    int id = rows.getInt("account_id");

                    if (!"ACTIVE".equals(rows.getString("status"))) {
                        throw new IllegalStateException("Account " + id + " is inactive.");
                    }
                    if (OPENING_BALANCE.compareTo(rows.getBigDecimal("balance")) != 0) {
                        throw new IllegalStateException(
                                "Account " + id + " must start with Rs. 10000.00.");
                    }

                    accountIds.add(id);
                }
            }

            if (accountIds.size() != 100) {
                throw new IllegalStateException(
                        "Expected 100 benchmark accounts from 2001 to 2100. Found "
                                + accountIds.size() + ".");
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM bank_transaction LIMIT 1");
                 ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    throw new IllegalStateException(
                            "Benchmark transaction history already contains data.");
                }
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM failed_transaction LIMIT 1");
                 ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    throw new IllegalStateException(
                            "Benchmark failed_transaction contains previous failure records. "
                                    + "Review them before starting a new run.");
                }
            }

            return List.copyOf(accountIds);
        }
    }

    public static void main(String[] args) throws SQLException {
        List<Integer> accountIds = verifyStartingState();
        System.out.printf(
                "Benchmark ready: %d active accounts, Rs. 10000.00 each, no transactions or failure records.%n",
                accountIds.size());
    }
}