package com.banking;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class WorkloadGenerator {

    public static List<TransactionRequest> generate(
            List<Integer> accountIds, int requestCount, long seed) {

        List<Integer> accounts = List.copyOf(accountIds);

        if (accounts.size() < 2) {
            throw new IllegalArgumentException("Provide at least two accounts.");
        }
        if (accounts.stream().distinct().count() != accounts.size()) {
            throw new IllegalArgumentException("Account IDs must be unique.");
        }
        if (requestCount < 1) {
            throw new IllegalArgumentException("Request count must be at least 1.");
        }

        Random random = new Random(seed);
        List<TransactionRequest> requests = new ArrayList<>(requestCount);

        for (int i = 0; i < requestCount; i++) {
            String transactionId = "SIM-" + seed + "-" + (i + 1);

            int accountIndex = random.nextInt(accounts.size());
            int accountId = accounts.get(accountIndex);

            // Generate Rs. 1.00 through Rs. 1,000.00 using whole paise.
            int paise = 100 + random.nextInt(99_901);
            BigDecimal amount = BigDecimal.valueOf(paise, 2);

            TransactionRequest request = switch (random.nextInt(3)) {
                case 0 -> TransactionRequest.deposit(transactionId, accountId, amount);
                case 1 -> TransactionRequest.withdrawal(transactionId, accountId, amount);
                default -> {
                    // Pick from the other accounts, skipping the source index.
                    int destinationIndex = random.nextInt(accounts.size() - 1);
                    if (destinationIndex >= accountIndex) {
                        destinationIndex++;
                    }
                    yield TransactionRequest.transfer(
                            transactionId, accountId, accounts.get(destinationIndex), amount);
                }
            };

            requests.add(request);
        }

        return List.copyOf(requests);
    }
}