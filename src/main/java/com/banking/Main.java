package com.banking;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Scanner;
import java.util.UUID;

public class Main {

    public static void main(String[] args) {
        try (Scanner scanner = new Scanner(System.in)) {
            displayBalances();

            System.out.print("Transfer Rs. 3000.00 from 1001 to 1002? (yes/no): ");
            if (!scanner.hasNextLine() || !scanner.nextLine().trim().equalsIgnoreCase("yes")) {
                return;
            }

            String transactionId = UUID.randomUUID().toString();

            TransactionRequest request = TransactionRequest.transfer(
                    transactionId, 1001, 1002, new BigDecimal("3000.00"));

            System.out.println("Transaction ID: " + transactionId);

            TransactionRepository.Outcome outcome = TransactionDispatcher.execute(request);
            System.out.println("Transfer result: " + outcome);

            displayBalances();

        } catch (IllegalArgumentException e) {
            System.err.println("Transfer rejected: " + e.getMessage());
        } catch (IllegalStateException e) {
            System.err.println("Configuration error: " + e.getMessage());
        } catch (SQLException e) {
            System.err.println("Database error: " + e.getMessage());
        }
    }

    private static void displayBalances() throws SQLException {
        String sql = """
                SELECT account_id, balance, status
                FROM account
                WHERE account_id IN (1001, 1002)
                ORDER BY account_id
                """;

        try (Connection connection = DatabaseConnection.open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet accounts = statement.executeQuery()) {

            System.out.println("Account | Balance | Status");
            while (accounts.next()) {
                System.out.printf("%d | %s | %s%n",
                        accounts.getInt("account_id"),
                        accounts.getBigDecimal("balance").toPlainString(),
                        accounts.getString("status"));
            }
        }
    }
}