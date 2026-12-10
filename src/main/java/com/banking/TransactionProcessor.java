package com.banking;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class TransactionProcessor implements AutoCloseable {

    private final ThreadPoolExecutor executor;

    public TransactionProcessor(int workerCount, int queueCapacity) {
        if (workerCount < 1 || queueCapacity < 1) {
            throw new IllegalArgumentException(
                    "Worker count and queue capacity must both be at least 1.");
        }

        executor = new ThreadPoolExecutor(
                workerCount,
                workerCount,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    public <T> Future<T> submit(Callable<T> transaction) {
        return executor.submit(transaction);
    }

    @Override
    public void close() {
        executor.close();
    }
}