-- ============================================================
-- AICIT Platform – V18: Career Connect Module
-- Jobs & Career Opportunities Portal
-- Idempotent (IF NOT EXISTS / ON CONFLICT DO NOTHING).
-- ============================================================

-- 1. Job categories ─────────────────────────────────────────
CREATE TABLE IF NOT EXISTS job_categories (
    id          BIGSERIAL    NOT NULL,
    name        VARCHAR(100) NOT NULL,
    slug        VARCHAR(100) NOT NULL,
    description TEXT,
    is_active   BOOLEAN      NOT NULL DEFAULT TRUE,
    sort_order  INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT pk_job_categories     PRIMARY KEY (id),
    CONSTRAINT uq_job_category_slug  UNIQUE (slug)
);

-- 2. Job listings ─────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS jobs (
    id                 BIGSERIAL     NOT NULL,
    title              VARCHAR(200)  NOT NULL,
    company_name       VARCHAR(200)  NOT NULL,
    category_id        BIGINT        REFERENCES job_categories(id),
    job_type           VARCHAR(30)   NOT NULL DEFAULT 'FULL_TIME',
    location_city      VARCHAR(100),
    location_state     VARCHAR(100),
    is_work_from_home  BOOLEAN       NOT NULL DEFAULT FALSE,
    salary_min         NUMERIC(12,2),
    salary_max         NUMERIC(12,2),
    salary_display     VARCHAR(100),
    qualification      TEXT,
    experience_level   VARCHAR(50)   NOT NULL DEFAULT 'FRESHER',
    skills_required    TEXT,
    description        TEXT          NOT NULL,
    responsibilities   TEXT,
    benefits           TEXT,
    application_deadline DATE,
    vacancies          INTEGER,
    contact_email      VARCHAR(255),
    external_apply_url VARCHAR(500),
    status             VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    is_featured        BOOLEAN       NOT NULL DEFAULT FALSE,
    view_count         INTEGER       NOT NULL DEFAULT 0,
    application_count  INTEGER       NOT NULL DEFAULT 0,
    created_by         BIGINT        REFERENCES admin_users(id),
    published_at       TIMESTAMP,
    closed_at          TIMESTAMP,
    created_at         TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at         TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT pk_jobs        PRIMARY KEY (id),
    CONSTRAINT chk_job_type   CHECK (job_type IN (
        'FULL_TIME','PART_TIME','INTERNSHIP','FREELANCE','CONTRACT','WORK_FROM_HOME'
    )),
    CONSTRAINT chk_job_status CHECK (status IN ('DRAFT','PUBLISHED','CLOSED','ARCHIVED')),
    CONSTRAINT chk_exp_level  CHECK (experience_level IN (
        'FRESHER','ZERO_TO_ONE','ONE_TO_THREE','THREE_TO_FIVE','FIVE_PLUS'
    )),
    CONSTRAINT chk_salary_range CHECK (salary_max IS NULL OR salary_min IS NULL OR salary_max >= salary_min)
);

CREATE INDEX IF NOT EXISTS idx_jobs_status       ON jobs (status);
CREATE INDEX IF NOT EXISTS idx_jobs_category     ON jobs (category_id);
CREATE INDEX IF NOT EXISTS idx_jobs_job_type     ON jobs (job_type);
CREATE INDEX IF NOT EXISTS idx_jobs_featured     ON jobs (is_featured, status);
CREATE INDEX IF NOT EXISTS idx_jobs_deadline     ON jobs (application_deadline, status);
CREATE INDEX IF NOT EXISTS idx_jobs_location     ON jobs (location_state, location_city);
CREATE INDEX IF NOT EXISTS idx_jobs_created_at   ON jobs (created_at DESC);

-- 3. Job applications ──────────────────────────────────────────
CREATE TABLE IF NOT EXISTS job_applications (
    id                   BIGSERIAL     NOT NULL,
    job_id               BIGINT        NOT NULL REFERENCES jobs(id),
    reference_number     VARCHAR(30)   NOT NULL,
    -- Applicant details
    full_name            VARCHAR(200)  NOT NULL,
    email                VARCHAR(255)  NOT NULL,
    mobile               VARCHAR(15)   NOT NULL,
    city                 VARCHAR(100),
    state                VARCHAR(100),
    qualification        VARCHAR(200),
    computer_courses     TEXT,
    skills               TEXT,
    experience_summary   TEXT,
    -- Institute linkage
    institute_id         BIGINT        REFERENCES institutes(id),
    institute_name_text  VARCHAR(300),
    is_independent       BOOLEAN       NOT NULL DEFAULT FALSE,
    -- Resume
    resume_filename      VARCHAR(300),
    resume_data          BYTEA,
    resume_mime_type     VARCHAR(100),
    resume_uploaded_at   TIMESTAMP,
    -- Consent
    consent_given        BOOLEAN       NOT NULL DEFAULT FALSE,
    -- Status tracking
    status               VARCHAR(30)   NOT NULL DEFAULT 'APPLIED',
    status_note          VARCHAR(1000),
    -- Email notification tracking
    confirmation_sent    BOOLEAN       NOT NULL DEFAULT FALSE,
    last_notified_status VARCHAR(30),
    last_notified_at     TIMESTAMP,
    -- Review info
    reviewed_by          BIGINT        REFERENCES admin_users(id),
    reviewed_at          TIMESTAMP,
    -- Timestamps
    applied_at           TIMESTAMP     NOT NULL DEFAULT now(),
    created_at           TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at           TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT pk_job_applications       PRIMARY KEY (id),
    CONSTRAINT uq_app_reference          UNIQUE (reference_number),
    CONSTRAINT uq_app_job_email          UNIQUE (job_id, email),
    CONSTRAINT chk_app_status CHECK (status IN (
        'APPLIED','UNDER_REVIEW','SHORTLISTED','INTERVIEW_SCHEDULED',
        'SELECTED','NOT_SELECTED'
    ))
);

CREATE INDEX IF NOT EXISTS idx_app_job_id        ON job_applications (job_id);
CREATE INDEX IF NOT EXISTS idx_app_email         ON job_applications (email);
CREATE INDEX IF NOT EXISTS idx_app_status        ON job_applications (status);
CREATE INDEX IF NOT EXISTS idx_app_institute     ON job_applications (institute_id);
CREATE INDEX IF NOT EXISTS idx_app_reference     ON job_applications (reference_number);
CREATE INDEX IF NOT EXISTS idx_app_applied_at    ON job_applications (applied_at DESC);
CREATE INDEX IF NOT EXISTS idx_app_inst_status   ON job_applications (institute_id, status);

-- 4. Seed job categories ──────────────────────────────────────
INSERT INTO job_categories (name, slug, description, sort_order) VALUES
  ('Computer Operator',    'computer-operator',    'Data entry, MIS, computer operations', 1),
  ('Data Entry',           'data-entry',           'Data entry operator and related roles', 2),
  ('Accounts & Finance',   'accounts-finance',     'Tally, accounting, finance roles',      3),
  ('Back Office',          'back-office',          'Back office executive, admin support',  4),
  ('Graphic Design',       'graphic-design',       'Graphic designer, DTP operator',        5),
  ('IT Support',           'it-support',           'IT support, hardware, networking',      6),
  ('Software Development', 'software-development', 'Software developer, programmer',        7),
  ('Digital Marketing',    'digital-marketing',    'SEO, social media, digital marketing',  8),
  ('Telecalling',          'telecalling',          'Telecaller, customer support',          9),
  ('Other',                'other',                'Other computer and IT roles',          10)
ON CONFLICT (slug) DO NOTHING;
