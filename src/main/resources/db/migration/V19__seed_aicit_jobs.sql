-- ============================================================
-- AICIT Platform – V19: Seed AICIT Job Listings
-- Three DRAFT job listings for review and configuration before publishing.
-- Admin must set salary, location, vacancies, deadline and publish.
-- Idempotent: ON CONFLICT DO NOTHING on title+company_name.
-- ============================================================

-- Ensure "Other" category exists (seed may not have run yet in some environments)
INSERT INTO job_categories (name, slug, description, sort_order, is_active)
VALUES ('Other', 'other', 'Other computer and IT roles', 10, TRUE)
ON CONFLICT (slug) DO NOTHING;

-- ── 1. Institute Relationship Executive ───────────────────────
INSERT INTO jobs (
    title, company_name, category_id,
    job_type, experience_level,
    qualification, skills_required,
    description, responsibilities,
    benefits, status, is_featured,
    view_count, application_count,
    created_at, updated_at
)
SELECT
    'Institute Relationship Executive',
    'AICIT – All India Council for Information Technology',
    (SELECT id FROM job_categories WHERE slug = 'other' LIMIT 1),
    'FULL_TIME', 'FRESHER',
    '12th Pass or Graduate in any stream',
    'Communication skills, Hindi, Marathi, MS Office basics',
    E'AICIT is looking for a motivated and communicative Institute Relationship Executive to join our growing team.\n\nYou will be the first point of contact for computer institute owners across your region — introducing them to AICIT''s certification services, handling their enquiries and guiding them through the onboarding process.\n\nThis is a field-oriented role with significant interaction with institute owners and education professionals.',
    E'• Reach out to computer institute owners and introduce AICIT certification services\n• Explain the benefits of AICIT affiliation and answer queries clearly\n• Follow up with prospective institutes and maintain a pipeline\n• Guide institutes through the onboarding and registration process\n• Coordinate with the AICIT central team for approvals and documentation\n• Maintain accurate records of outreach, meetings and conversions\n• Represent AICIT professionally at all times',
    E'• Fixed monthly salary (to be configured before publishing)\n• Performance-based incentives\n• Travel allowance\n• Training and onboarding support from the AICIT team\n• Career growth in a rapidly expanding organization',
    'DRAFT', FALSE,
    0, 0,
    NOW(), NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM jobs
    WHERE title = 'Institute Relationship Executive'
      AND company_name = 'AICIT – All India Council for Information Technology'
);

-- ── 2. Business Development & Marketing Executive ─────────────
INSERT INTO jobs (
    title, company_name, category_id,
    job_type, experience_level,
    qualification, skills_required,
    description, responsibilities,
    benefits, status, is_featured,
    view_count, application_count,
    created_at, updated_at
)
SELECT
    'Business Development & Marketing Executive',
    'AICIT – All India Council for Information Technology',
    (SELECT id FROM job_categories WHERE slug = 'digital-marketing' LIMIT 1),
    'FULL_TIME', 'ZERO_TO_ONE',
    'Graduate in any stream (Marketing or Business preferred)',
    'Business development, marketing campaigns, relationship management, MS Office, communication',
    E'AICIT is hiring a Business Development & Marketing Executive to drive partnership growth and promote our certification services to computer institutes across India.\n\nYou will be responsible for identifying new partnership opportunities, managing marketing campaigns and building lasting relationships with institute owners. This role combines field sales with digital marketing and strategic communication.',
    E'• Identify and generate new institute partnership leads\n• Promote AICIT''s certification services and value proposition effectively\n• Plan and execute marketing campaigns (online and offline)\n• Build and maintain strong relationships with existing partner institutes\n• Track campaign performance and prepare periodic reports\n• Collaborate with the team on content, materials and strategy\n• Represent AICIT at education expos and regional events where applicable',
    E'• Competitive monthly salary (to be configured before publishing)\n• Performance incentives on new partnerships\n• Marketing budget for campaigns\n• Training, tools and support from the central AICIT team\n• Fast-track career growth in a scaling organization',
    'DRAFT', FALSE,
    0, 0,
    NOW(), NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM jobs
    WHERE title = 'Business Development & Marketing Executive'
      AND company_name = 'AICIT – All India Council for Information Technology'
);

-- ── 3. Java Backend Software Engineer ─────────────────────────
INSERT INTO jobs (
    title, company_name, category_id,
    job_type, experience_level,
    qualification, skills_required,
    description, responsibilities,
    benefits, status, is_featured,
    view_count, application_count,
    created_at, updated_at
)
SELECT
    'Java Backend Software Engineer',
    'AICIT – All India Council for Information Technology',
    (SELECT id FROM job_categories WHERE slug = 'software-development' LIMIT 1),
    'FULL_TIME', 'ONE_TO_THREE',
    'B.E. / B.Tech / MCA / BCA in Computer Science or related field',
    'Java, Spring Boot, REST APIs, Hibernate, JPA, SQL, PostgreSQL, Git, debugging, performance optimization',
    E'AICIT is building its next generation of platform features and is looking for a skilled Java Backend Software Engineer to join the core team.\n\nYou will design, build and maintain backend services that power the AICIT certification and institute management platform. The role involves writing clean, production-ready Java code, integrating APIs, managing database interactions and collaborating on architecture decisions.',
    E'• Design and develop RESTful APIs using Java and Spring Boot\n• Build and maintain JPA/Hibernate-based data models for PostgreSQL\n• Write efficient SQL queries and manage database schema migrations\n• Debug production issues, optimize performance and reduce technical debt\n• Integrate third-party services and APIs as required\n• Write unit and integration tests to ensure code reliability\n• Collaborate with frontend engineers on API contracts\n• Participate in code reviews and contribute to architecture discussions',
    E'• Competitive salary based on experience (to be configured before publishing)\n• Remote-friendly working arrangement\n• Work on a real, live product used by institutes across India\n• Fast-paced, collaborative environment\n• Learning budget and access to technical resources',
    'DRAFT', FALSE,
    0, 0,
    NOW(), NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM jobs
    WHERE title = 'Java Backend Software Engineer'
      AND company_name = 'AICIT – All India Council for Information Technology'
);
