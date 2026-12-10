USE banking_transaction_benchmark;

CREATE INDEX idx_transaction_status_reason
    ON bank_transaction (status, outcome_reason);

CREATE INDEX idx_transaction_source_recent
    ON bank_transaction (source_account_id, created_at DESC, transaction_id DESC);

ANALYZE TABLE bank_transaction;