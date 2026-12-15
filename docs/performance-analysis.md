# NexaBank transaction benchmark

**20 workers completed 50,000 requests in 26.666 seconds**, a 5.81× speedup over one worker. All four runs finished with zero technical failures. The last doubling from 10 to 20 workers saved 4.463 seconds, a smaller gain than the 14.044 seconds saved by moving from 5 to 10.

## Results for 15 December 2026

| Workers | Successful | Rejected | Failed | Seconds | Requests/s | Speedup | Efficiency |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 49,198 | 802 | 0 | 154.921 | 322.74 | 1.00× | 100.00% |
| 5 | 49,197 | 803 | 0 | 45.173 | 1,106.84 | 3.43× | 68.59% |
| 10 | 49,196 | 804 | 0 | 31.129 | 1,606.22 | 4.98× | 49.77% |
| 20 | 49,196 | 804 | 0 | 26.666 | 1,875.03 | 5.81× | 29.05% |

Across 200,000 requests, 196,787 succeeded and 3,213 received business rejections. The runner counts every completed request in throughput, including rejections and technical failures. It reports elapsed seconds and throughput separately, rounding each for display.

### Throughput

![Throughput rose from 322.74 to 1,875.03 requests per second.](benchmark/throughput.png)

Throughput increased by 16.74% when the worker count doubled from 10 to 20. Twenty was the fastest configuration tested. One run per configuration cannot establish the optimal thread count or typical run-to-run variation.

### Elapsed time

![Processing time fell from 154.921 to 26.666 seconds.](benchmark/elapsed-time.png)

Using 20 workers saved 128.255 seconds per batch, an 82.79% reduction. Timing began after starting-state verification and workload generation. It included processor creation, request dispatch, database work, logging, result collection and processor shutdown.

### Speedup

![Speedup against one worker was 3.43×, 4.98× and 5.81× at 5, 10 and 20 workers.](benchmark/speedup.png)

Speedup equals the single-worker time divided by the measured batch time. All four configurations used the same connection pool settings.

### Parallel efficiency

![Parallel efficiency fell from 100% with one worker to 29.05% with 20 workers.](benchmark/efficiency.png)

Efficiency equals speedup divided by worker count, expressed as a percentage. It measures how closely performance approaches linear scaling. CPU utilization was not measured.

## Why scaling slows

- **Account locks.** InnoDB holds row locks acquired with `SELECT ... FOR UPDATE` until the transaction ends. Two workers updating the same account must take turns. Transfers lock both accounts in ascending ID order to reduce deadlock risk.
- **Connection capacity.** HikariCP allows up to 20 connections. Additional workers beyond that limit may wait for a connection. These runs do not establish whether any worker waited for the pool.
- **Commit and logging costs.** Database log writes, storage latency and application logging can limit throughput as concurrency increases.

To identify the dominant cost, repeat each configuration several times, report median throughput and compare InnoDB lock waits, connection acquisition times and disk latency during each run.

## Reproducing the comparison

1. Use Java 22 and the dedicated MySQL database `banking_transaction_benchmark`. Configure credentials locally through `DB_USER` and `DB_PASSWORD`. The benchmark pool uses a maximum of 20 connections and a minimum of one idle connection.
2. Save the previous run's results before running `sql/03_reset_benchmark.sql`. It deletes seed-42 simulation history and resets accounts 2001–2100. Verify 100 active accounts at ₹10,000 each, ₹1,000,000 in total, with empty transaction history. Check for old failure records separately.
3. Run `com.banking.BenchmarkRunner` with the VM option `-Dbanking.benchmarkUrl=jdbc:mysql://localhost:3306/banking_transaction_benchmark`, adjusting the host and port if needed. Keep logging settings fixed.
4. Use program arguments `1 50000`, `5 50000`, `10 50000` and `20 50000` in separate runs. Reset and verify the starting state before each run. Seed 42 fixes the submitted sequence of deposits, withdrawals and transfers. The runner limits outstanding requests to 100.
5. Capture the console summary and verify database integrity before resetting again. Workers may obtain locks in different orders, changing which requests have sufficient funds when processed. This can explain small differences in rejection counts.

## Database check after the 20-worker run

The reported verification matched all 50,000 distinct transaction IDs with 49,196 successes and 804 rejections. No negative balances or failure records were found. All 100 account balances reconciled. The final total matched opening funds plus successful deposits minus successful withdrawals, with a difference of ₹0.00. Transfers between benchmark accounts cancel out in the total.

## Earlier connection-handling experiment

These earlier measurements predate the reporting indexes. They are excluded from the graphs and speedup calculations.

| Workers | JDBC connection handling | Successful | Rejected | Failed | Elapsed (s) | Requests/s |
|---:|---|---:|---:|---:|---:|---:|
| 1 | New connection per request | 49,198 | 802 | 0 | 890.525 | 56.15 |
| 5 | New connection per request | 43,806 | 696 | 5,498 | 185.844 | 269.04 |
| 5 | HikariCP | 49,196 | 804 | 0 | 136.438 | 366.47 |
| 10 | HikariCP | 49,198 | 802 | 0 | 47.656 | 1,049.19 |
| 20 | HikariCP | 49,197 | 803 | 0 | 31.713 | 1,576.63 |

### Connection handling

At five workers, the first reported technical failure was a JDBC CommunicationsException while opening a client socket. The database contained 44,502 transaction records, matching the successful and rejected requests. The runner captured only the first exception, so the cause of the other failures remains unverified.

With a shared HikariCP pool capped at 20 connections, five workers completed the same workload with zero technical failures. Throughput rose from 269.04 to 366.47 requests/s (36.2%), and elapsed time fell by 49.406 seconds. Reusing connections addressed the repeated socket creation seen in the original configuration.
