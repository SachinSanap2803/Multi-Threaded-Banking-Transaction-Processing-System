package com.banking;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

public class BenchmarkRunner {

    private static final long SEED = 42L;
    private static final int MAX_IN_FLIGHT = 100;

    public static void main(String[] args) throws Exception {
        int workers = args.length > 0 ? Integer.parseInt(args[0]) : 5;
        int requestCount = args.length > 1 ? Integer.parseInt(args[1]) : 100;

        if (workers < 1 || requestCount < 1 || args.length > 2) {
            throw new IllegalArgumentException(
                    "Expected two positive numbers: worker count and request count.");
        }

        List<Integer> accountIds = BenchmarkSetup.verifyStartingState();
        List<TransactionRequest> workload =
                WorkloadGenerator.generate(accountIds, requestCount, SEED);

        int successful = 0;
        int rejected = 0;
        int failed = 0;
        String firstFailure = null;
        int nextRequest = 0;

        ArrayDeque<Future<TransactionRepository.Outcome>> pending = new ArrayDeque<>();
        long start = System.nanoTime();

        try (TransactionProcessor processor =
                     new TransactionProcessor(workers, MAX_IN_FLIGHT)) {

            while (nextRequest < workload.size() || !pending.isEmpty()) {
                // Limit outstanding work so the bounded queue cannot overflow.
                while (nextRequest < workload.size() && pending.size() < MAX_IN_FLIGHT) {
                    TransactionRequest request = workload.get(nextRequest);
                    pending.addLast(processor.submit(
                            () -> TransactionDispatcher.execute(request)));
                    nextRequest++;
                }

                try {
                    TransactionRepository.Outcome outcome = pending.removeFirst().get();
                    switch (outcome) {
                        case SUCCESS -> successful++;
                        case REJECTED -> rejected++;
                        case FAILED -> failed++;
                    }
                } catch (ExecutionException e) {
                    failed++;
                    if (firstFailure == null) {
                        Throwable cause = e.getCause();
                        firstFailure = cause.getClass().getSimpleName()
                                + ": " + cause.getMessage();
                    }
                }
            }
        }

        double seconds = (System.nanoTime() - start) / 1_000_000_000.0;
        int completed = successful + rejected + failed;

        System.out.printf(Locale.ROOT, """
                Workers:         %d
                Requests:        %d
                Successful:      %d
                Rejected:        %d
                Failed:          %d
                Elapsed seconds: %.3f
                Transactions/s:  %.2f
                %n""",
                workers, completed, successful, rejected, failed,
                seconds, completed / seconds);

        if (firstFailure != null) {
            System.out.println("First execution failure: " + firstFailure);
        }
    }
}