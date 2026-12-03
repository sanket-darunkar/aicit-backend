-- ============================================================
-- AICIT Platform – V16: Email notification idempotency flags
-- Prevents duplicate emails when a transaction is retried or a
-- hook fires twice. Non-destructive: adds nullable timestamps only.
-- ============================================================

ALTER TABLE certificate_batches
    ADD COLUMN IF NOT EXISTS application_notified_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS payment_notified_at     TIMESTAMP;
