# Banking transaction benchmark

The fastest measured configuration processed 50,000 requests in 31.713 seconds with 20 workers and HikariCP. MySQL recorded 49,197 successful operations and 803 insufficient-balance rejections. The runner reported zero technical failures.

## Test setup

The Java 22 runner submitted deposits, withdrawals, and transfers to a bounded worker pool backed by MySQL/InnoDB. Each run began with 100 active accounts (IDs 2001–2100), ₹10,000 per account, and empty transaction history. Seed 42 generated the same 50,000 requests in the same submission order. Concurrent execution could change the order in which requests acquired account locks and therefore which withdrawals or transfers had sufficient funds.

Timing started after account verification and workload generation. It covered dispatch, database operations, transaction logging, and collection of results. Throughput counts all processed requests, including business rejections and technical failures.

## Measured results

| Workers | JDBC connection handling | Successful | Rejected | Failed | Elapsed (s) | Requests/s |
|---:|---|---:|---:|---:|---:|---:|
| 1 | New connection per request | 49,198 | 802 | 0 | 890.525 | 56.15 |
| 5 | New connection per request | 43,806 | 696 | 5,498 | 185.844 | 269.04 |
| 5 | HikariCP | 49,196 | 804 | 0 | 136.438 | 366.47 |
| 10 | HikariCP | 49,198 | 802 | 0 | 47.656 | 1,049.19 |
| 20 | HikariCP | 49,197 | 803 | 0 | 31.713 | 1,576.63 |

## Connection handling

At five workers, the first reported technical failure was a JDBC CommunicationsException while opening a client socket. The database contained 44,502 transaction records, matching the successful and rejected requests. The runner captured only the first exception, so the cause of the other failures remains unverified.

With a shared HikariCP pool capped at 20 connections, five workers completed the same workload with zero technical failures. Throughput rose from 269.04 to 366.47 requests/s (36.2%), and elapsed time fell by 49.406 seconds. Reusing connections addressed the repeated socket creation seen in the original configuration.

## Worker scaling and limits

With pooling enabled, throughput increased 2.86× from five to ten workers and 1.50× from ten to twenty. The one-worker run used a fresh JDBC connection for each request, so comparisons against it combine the effects of concurrency and connection reuse.

Each configuration has one recorded run. The smaller gain from ten to twenty workers is consistent with workers competing for database resources. Requests targeting the same account must wait for its row lock. Database commit time and console logging can also limit throughput. Identifying their individual contributions would require lock-wait and I/O measurements. The reporting indexes were added after these runs.
