# SQL Query Analysis

The benchmark table contained 50,000 transactions. The row counts below are MySQL's `EXPLAIN` estimates.

| Query | Before adding indexes | After adding indexes |
|---|---|---|
| Find a transaction by ID | `PRIMARY` key lookup, 1 estimated row | Same plan. The primary key already supports this lookup. |
| Group failures and rejections by reason | Full table scan, 48,532 estimated rows | Range scan on `idx_transaction_status_reason`, 804 estimated rows |
| Find the latest 20 outgoing requests for account 2045 | Full table scan, 48,532 estimated rows, plus a sort | `idx_transaction_source_recent`, 354 estimated matches, no separate sort |

## Updated Report 2 — Rejections and technical failures

| Query stage | What MySQL did |
|---|---|
| Read business rejections | Used `idx_transaction_status_reason` on `bank_transaction` with `ref` access. The index covered the lookup and grouping columns. MySQL estimated 803 matching rows, which matched the 803 insufficient-balance rejections in the report. |
| Read technical failures | Scanned `failed_transaction` and used a temporary result to group failures by reason. The plan estimated one row. The benchmark recorded zero technical failures. |
| Combine and sort | Combined the two sets of counts with `UNION ALL`, then used a temporary result and `filesort` for the final `ORDER BY`. |

The covering index lets MySQL retrieve the rejected transactions without scanning all 50,000 transaction records. The final sort operates on the grouped report rows.

## Execution plans after indexing


![img.png](img.png)

![img_1.png](img_1.png)

![img_2.png](img_2.png)

The benchmark contained 50,000 transaction records. For the rejection report, MySQL estimated 804 matching index entries, close to the 803 rejections returned by the report. For the latest-20 query, the composite index matched both the account filter and the requested sort order, eliminating the separate sort. The row counts shown by EXPLAIN are optimizer estimates. Query execution times were not measured in this comparison.