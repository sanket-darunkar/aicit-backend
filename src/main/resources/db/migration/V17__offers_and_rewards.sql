-- ============================================================
-- AICIT Platform – V17: Offers & Rewards module
-- Dynamic, admin-managed reward programs with server-side
-- eligibility over existing certificate/payment data.
-- Idempotent (IF NOT EXISTS / ON CONFLICT DO NOTHING).
-- ============================================================
-- 1. Offer definitions (admin-authored, never code) -----------
CREATE TABLE IF NOT EXISTS offers (
    id                   BIGSERIAL     NOT NULL,
    code                 VARCHAR(60)   NOT NULL,
    title                VARCHAR(200)  NOT NULL,
    tagline              VARCHAR(300),
    description          TEXT,
    terms_and_conditions TEXT,
    metric               VARCHAR(40)   NOT NULL DEFAULT 'BATCH_SIZE',
    threshold            INTEGER       NOT NULL,
    discount_unit_price  NUMERIC(10,2),
    reward_type          VARCHAR(40)   NOT NULL DEFAULT 'CUSTOM',
    reward_title         VARCHAR(200),
    reward_description   TEXT,
    tiers_json           TEXT,
    status               VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    starts_on             DATE,
    ends_on               DATE,
    banner_data          BYTEA,
    banner_mime_type     VARCHAR(60),
    banner_updated_at    TIMESTAMP,
    created_by           BIGINT        REFERENCES admin_users(id),
    version              BIGINT        NOT NULL DEFAULT 0,
    created_at           TIMESTAMP     NOT NULL,
    updated_at           TIMESTAMP     NOT NULL,
    CONSTRAINT pk_offers        PRIMARY KEY (id),
    CONSTRAINT uq_offer_code    UNIQUE (code),
    CONSTRAINT chk_offer_metric CHECK (metric IN (
        'BATCH_SIZE','MONTHLY_CERTIFICATES','ANNUAL_CERTIFICATES','REFERRALS','CUSTOM'
    )),
    CONSTRAINT chk_offer_status CHECK (status IN ('DRAFT','ACTIVE','PAUSED','ARCHIVED')),
    CONSTRAINT chk_offer_window CHECK (ends_on IS NULL OR starts_on IS NULL OR ends_on >= starts_on)
);
CREATE INDEX IF NOT EXISTS idx_offer_status ON offers (status);
CREATE INDEX IF NOT EXISTS idx_offer_metric ON offers (metric);
-- 2. Institute claims -----------------------------------------
CREATE TABLE IF NOT EXISTS offer_claims (
    id               BIGSERIAL     NOT NULL,
    offer_id         BIGINT        NOT NULL REFERENCES offers(id),
    institute_id     BIGINT        NOT NULL REFERENCES institutes(id),
    batch_id         BIGINT        REFERENCES certificate_batches(id),
    period_key       VARCHAR(20)   NOT NULL,
    tier_label       VARCHAR(60),
    status           VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    institute_note   VARCHAR(1000),
    reviewed_by      BIGINT        REFERENCES admin_users(id),
    reviewed_at      TIMESTAMP,
    review_note      VARCHAR(1000),
    fulfilled_at     TIMESTAMP,
    fulfilment_note  VARCHAR(1000),
    created_at       TIMESTAMP     NOT NULL,
    updated_at       TIMESTAMP     NOT NULL,
    CONSTRAINT pk_offer_claims     PRIMARY KEY (id),
    CONSTRAINT uq_offer_claim_once  UNIQUE (offer_id, institute_id, period_key),
    CONSTRAINT chk_claim_status    CHECK (status IN ('PENDING','APPROVED','REJECTED','FULFILLED'))
);
CREATE INDEX IF NOT EXISTS idx_claim_institute ON offer_claims (institute_id);
CREATE INDEX IF NOT EXISTS idx_claim_status    ON offer_claims (status);
CREATE INDEX IF NOT EXISTS idx_claim_offer     ON offer_claims (offer_id);
-- 3. Eligibility query support --------------------------------
-- Monthly/annual certificate counts filter on (institute_id, created_at)
CREATE INDEX IF NOT EXISTS idx_cert_inst_created_status
    ON certificates (institute_id, created_at, status);
-- Batch-volume eligibility: (institute_id, payment_status, certificate_count)
CREATE INDEX IF NOT EXISTS idx_batch_inst_pay_count
    ON certificate_batches (institute_id, payment_status, certificate_count DESC);
-- 4. Seed the initial offers (data rows — fully editable by admin) --
INSERT INTO offers (code, title, tagline, description, terms_and_conditions,
                    metric, threshold, discount_unit_price, reward_type,
                    reward_title, reward_description, tiers_json,
                    status, starts_on, ends_on, created_at, updated_at)
VALUES (
    'DIGITAL_GROWTH_2027',
    'Digital Institute Growth Program',
    'Apply for 200 certificates in one batch at ₹100 each — get a free institute website.',
    'From 01 January 2027, institutes applying for 200 or more certificates in a single batch '
    'pay a special offer rate of ₹100 per certificate (instead of ₹250) and receive a '
    'professionally built institute website free of cost. Choose between the Standard website '
    '(worth ₹20,000) or the Premium website with WhatsApp integration (worth ₹22,500). '
    'The batch must be fully paid before the reward can be claimed.',
    'One reward per institute for this program. The qualifying batch must be a single batch '
    'of at least 200 certificates, paid in full via UPI. Website delivery timeline is 6–8 '
    'weeks from claim approval. Domain and hosting for the first year are included.',
    'BATCH_SIZE', 200, 100.00, 'FREE_WEBSITE',
    'Free Institute Website',
    'A professionally designed website for your institute, delivered by the AICIT web team.',
    '[{"label":"STANDARD","value":"₹20,000","description":"Free institute website — 5 pages, mobile friendly, SEO ready."},'
    '{"label":"PREMIUM","value":"₹22,500","description":"Standard website + WhatsApp integration for enquiries and notifications."}]',
    'ACTIVE', DATE '2027-01-01', NULL, now(), now()
),
(
    'MONTHLY_EXCELLENCE',
    'Monthly Institute Excellence Award',
    '100 eligible certificates in one calendar month earns recognition and a memento.',
    'Every calendar month, institutes that issue 100 or more eligible (paid) certificates '
    'within the month are recognised with the AICIT Institute Excellence Award: an '
    'appreciation certificate, public recognition on the AICIT portal, and a commemorative '
    'memento delivered to the institute.',
    'Eligible certificates are those with paid batches in APPROVED or ISSUED status during '
    'the same calendar month (IST). One award per institute per calendar month. Mementos '
    'are dispatched within 4 weeks of claim approval.',
    'MONTHLY_CERTIFICATES', 100, NULL, 'MEMENTO',
    'Excellence Award — Recognition & Memento',
    'Appreciation certificate, portal recognition and a commemorative memento.',
    NULL,
    'ACTIVE', DATE '2026-01-01', NULL, now(), now()
)
ON CONFLICT (code) DO NOTHING;
