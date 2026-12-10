package com.banking;

import com.zaxxer.hikari.HikariDataSource;
import io.github.cdimascio.dotenv.Dotenv;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public final class DatabaseConnection {

    private static final Dotenv ENV = Dotenv.load();
    private static final String BENCHMARK_URL =
            System.getProperty("banking.benchmarkUrl");
    private static final String BENCHMARK_DATABASE =
            "banking_transaction_benchmark";

    private DatabaseConnection() {
    }

    public static Connection open() throws SQLException {
        if (BENCHMARK_URL == null) {
            return DriverManager.getConnection(
                    requiredValue("DB_URL"),
                    requiredValue("DB_USER"),
                    requiredValue("DB_PASSWORD")
            );
        }

        Connection connection = BenchmarkPool.INSTANCE.getConnection();

        try {
            if (!BENCHMARK_DATABASE.equals(connection.getCatalog())) {
                throw new SQLException(
                        "Benchmark mode requires the banking_transaction_benchmark database.");
            }
            return connection;
        } catch (SQLException e) {
            try {
                connection.close();
            } catch (SQLException closeError) {
                e.addSuppressed(closeError);
            }
            throw e;
        }
    }

    // Java initializes this shared pool once, on the first benchmark connection.
    private static final class BenchmarkPool {
        private static final HikariDataSource INSTANCE = createPool();

        private static HikariDataSource createPool() {
            HikariDataSource pool = new HikariDataSource();
            pool.setPoolName("BankingBenchmarkPool");
            pool.setJdbcUrl(BENCHMARK_URL);
            pool.setUsername(requiredValue("DB_USER"));
            pool.setPassword(requiredValue("DB_PASSWORD"));
            pool.setMaximumPoolSize(20);
            pool.setMinimumIdle(1);

            Runtime.getRuntime().addShutdownHook(
                    new Thread(pool::close, "benchmark-pool-shutdown")
            );
            return pool;
        }
    }

    private static String requiredValue(String key) {
        String value = ENV.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing value in .env: " + key);
        }
        return value;
    }
}