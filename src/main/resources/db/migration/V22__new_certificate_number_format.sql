-- ============================================================
-- AICIT Platform – V22: New certificate number format
--
-- From this migration onwards, certificate numbers use the format:
--   {2 uppercase letters (no O, no I)}{6 random digits}  — 8 chars
--   e.g. RX784291, MK583927
--
-- Existing certificates in the legacy AICIT-YYYY-XXXXXX format
-- (up to 15 chars) are NOT modified. The VARCHAR(30) column already
-- accommodates both formats. The existing UNIQUE constraint on
-- certificate_number continues to enforce database-level uniqueness
-- for both old and new numbers.
--
-- No schema change is required; this migration is a checkpoint
-- document confirming backward compatibility and the generation
-- strategy switch.
-- ============================================================

-- Confirm the unique constraint exists (no-op if already present).
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'uq_cert_number'
          AND conrelid = 'certificates'::regclass
    ) THEN
        ALTER TABLE certificates
            ADD CONSTRAINT uq_cert_number UNIQUE (certificate_number);
    END IF;
END $$;
