package com.banking;

import org.junit.jupiter.api.Test;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TransactionProcessorTest {

    @Test
    void fullQueueRejectsThirdTaskAndAllowsRetry() throws Exception {
        CountDownLatch firstTaskStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstTask = new CountDownLatch(1);

        try (TransactionProcessor processor = new TransactionProcessor(1, 1)) {
            Future<String> first = processor.submit(() -> {
                firstTaskStarted.countDown();
                releaseFirstTask.await();
                return "first completed";
            });

            Callable<String> thirdTask = () -> "third completed";
            Future<String> second;

            try {
                assertTrue(firstTaskStarted.await(5, TimeUnit.SECONDS),
                        "The worker did not start the first task");

                second = processor.submit(() -> "second completed");

                assertThrows(RejectedExecutionException.class,
                        () -> processor.submit(thirdTask));
            } finally {
                // Release the worker even if an assertion fails.
                releaseFirstTask.countDown();
            }

            assertEquals("first completed", first.get(5, TimeUnit.SECONDS));
            assertEquals("second completed", second.get(5, TimeUnit.SECONDS));

            Future<String> retry = processor.submit(thirdTask);
            assertEquals("third completed", retry.get(5, TimeUnit.SECONDS));
        }
    }
}