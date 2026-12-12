package com.banking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class FailureRecorder {

    private static final Logger LOG =
            LoggerFactory.getLogger(FailureRecorder.class);

    public enum Stage {
        CONNECT, PROCESS, COMMIT
    }

    private FailureRecorder() {
    }

    public static void record(String transactionId,
                              TransactionRequest.Type type,
                              Stage stage,
                              SQLException failure) {

        String reason = switch (stage) {
            case CONNECT ->
                    "Could not open the transaction connection.";

            case PROCESS ->
                    "Database error while processing the transaction.";

            case COMMIT ->
                    "Commit reported an error. Verify the stored transaction outcome.";
        };

        String errorCategory = failure.getClass().getSimpleName();

        String result = stage == Stage.COMMIT
                ? "UNKNOWN" : "FAILED";

        LOG.atError()
                .addKeyValue("transactionId", transactionId)
                .addKeyValue("operation", type.name())
                .addKeyValue("stage", stage.name())
                .addKeyValue("result", result)
                .addKeyValue("errorCategory", errorCategory)
                .addKeyValue("sqlState", failure.getSQLState())
                .addKeyValue("vendorCode", failure.getErrorCode())
                .log(reason);

        String sql = """
                INSERT INTO failed_transaction
                    (transaction_id, transaction_type, failure_stage,
                     error_category, failure_reason, sql_state,
                     vendor_error_code)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        boolean recordSaved = false;

        // Use a separate connection so the original rollback
        // cannot remove the failure record.
        try (Connection connection = DatabaseConnection.open()) {

            connection.setAutoCommit(true);

            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

                statement.setString(1, transactionId);
                statement.setString(2, type.name());
                statement.setString(3, stage.name());
                statement.setString(4, errorCategory);
                statement.setString(5, reason);
                statement.setString(6, failure.getSQLState());
                statement.setInt(7, failure.getErrorCode());

                if (statement.executeUpdate() != 1) {
                    throw new SQLException(
                            "Expected exactly one failure record.");
                }

                recordSaved = true;

                LOG.atDebug()
                        .addKeyValue("transactionId", transactionId)
                        .addKeyValue("operation", type.name())
                        .addKeyValue("stage", stage.name())
                        .log("Failure record saved successfully.");
            }

        } catch (SQLException | RuntimeException recordingError) {

            // Preserve the original transaction exception.
            if (recordingError != failure) {
                failure.addSuppressed(recordingError);
            }

            LOG.atError()
                    .addKeyValue("transactionId", transactionId)
                    .addKeyValue("operation", type.name())
                    .addKeyValue("stage", stage.name())
                    .addKeyValue("recordSaved", recordSaved)
                    .addKeyValue("recorderError",
                            recordingError.getClass().getSimpleName())
                    .log(recordSaved
                            ? "Cleanup failed after saving the failure record."
                            : "Could not confirm failure record persistence.");
        }
    }
}