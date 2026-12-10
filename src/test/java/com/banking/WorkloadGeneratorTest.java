package com.banking;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WorkloadGeneratorTest {

    private static final List<Integer> ACCOUNTS = List.of(1001, 1002, 1003);
    private static final long SEED = 42L;

    @Test
    void generatesFiftyThousandRequestsWithUniqueIds() {
        List<TransactionRequest> requests =
                WorkloadGenerator.generate(ACCOUNTS, 50_000, SEED);

        assertEquals(50_000, requests.size());

        Set<String> ids = new HashSet<>();
        for (TransactionRequest request : requests) {
            assertTrue(ids.add(request.transactionId()),
                    () -> "Duplicate transaction ID: " + request.transactionId());
        }
    }

    @Test
    void sameInputsProduceTheSameRequestsInTheSameOrder() {
        List<TransactionRequest> first =
                WorkloadGenerator.generate(ACCOUNTS, 50_000, SEED);

        List<TransactionRequest> second =
                WorkloadGenerator.generate(ACCOUNTS, 50_000, SEED);

        assertIterableEquals(first, second);
    }
}