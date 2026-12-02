-- ============================================================
-- AICIT Platform – V15: Performance indexes
-- Adds composite indexes for the most frequent query patterns
-- that were previously relying on single-column scans + filter.
-- All statements are idempotent (IF NOT EXISTS).
-- ============================================================
-- certificates: institute list page — filters (institute_id, status) + order by created_at
CREATE INDEX IF NOT EXISTS idx_cert_inst_status
    ON certificates (institute_id, status);
CREATE INDEX IF NOT EXISTS idx_cert_inst_created
    ON certificates (institute_id, created_at DESC);
-- certificates: batch detail page — filters (batch_id, status)
CREATE INDEX IF NOT EXISTS idx_cert_batch_status
    ON certificates (batch_id, status);
-- certificate_batches: institute batches page — filters (institute_id, payment_status)
CREATE INDEX IF NOT EXISTS idx_batch_inst_pay
    ON certificate_batches (institute_id, payment_status);
CREATE INDEX IF NOT EXISTS idx_batch_inst_status
    ON certificate_batches (institute_id, batch_status);
-- audit_logs: dashboard activity feed — always ordered by created_at DESC
CREATE INDEX IF NOT EXISTS idx_audit_created_desc
    ON audit_logs (created_at DESC);
