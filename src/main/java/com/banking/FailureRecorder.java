package com.banking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class FailureRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(FailureRecorder.class);

    public enum Stage {
        CONNECT, PROCESS, COMMIT
    }

    private FailureRecorder() {
    }

    public static void record(String transactionId, TransactionRequest.Type type,
                              Stage stage, SQLException failure) {

        String reason = switch (stage) {
            case CONNECT -> "Could not open the transaction connection.";
            case PROCESS -> "Database error while processing the transaction.";
            case COMMIT -> "Commit reported an error. Verify the stored transaction outcome.";
        };

        LOG.atError()
                .addKeyValue("transactionId", transactionId)
                .addKeyValue("operation", type.name())
                .addKeyValue("stage", stage.name())
                .addKeyValue("errorCategory", failure.getClass().getSimpleName())
                .addKeyValue("sqlState", failure.getSQLState())
                .addKeyValue("vendorCode", failure.getErrorCode())
                .log(reason);

        String sql = """
                INSERT INTO failed_transaction
                    (transaction_id, transaction_type, failure_stage, error_category,
                     failure_reason, sql_state, vendor_error_code)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = DatabaseConnection.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, transactionId);
            statement.setString(2, type.name());
            statement.setString(3, stage.name());
            statement.setString(4, failure.getClass().getSimpleName());
            statement.setString(5, reason);
            statement.setString(6, failure.getSQLState());
            statement.setInt(7, failure.getErrorCode());
            statement.executeUpdate();

        } catch (SQLException | RuntimeException recordingError) {
            failure.addSuppressed(recordingError);

            LOG.atError()
                    .addKeyValue("transactionId", transactionId)
                    .addKeyValue("operation", type.name())
                    .addKeyValue("stage", stage.name())
                    .addKeyValue("recorderError", recordingError.getClass().getSimpleName())
                    .log("Could not save the failure record to MySQL.");
        }
    }
}