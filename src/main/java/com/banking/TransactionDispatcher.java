package com.banking;

import java.sql.SQLException;

public class TransactionDispatcher {

    public static TransactionRepository.Outcome execute(TransactionRequest request)
            throws SQLException {

        return switch (request.type()) {
            case DEPOSIT -> DepositService.deposit(
                    request.transactionId(),
                    request.destinationAccountId(),
                    request.amount()
            );

            case WITHDRAWAL -> WithdrawalService.withdraw(
                    request.transactionId(),
                    request.sourceAccountId(),
                    request.amount()
            );

            case TRANSFER -> TransferService.transferForProcessing(
                    request.transactionId(),
                    request.sourceAccountId(),
                    request.destinationAccountId(),
                    request.amount()
            );
        };
    }
}