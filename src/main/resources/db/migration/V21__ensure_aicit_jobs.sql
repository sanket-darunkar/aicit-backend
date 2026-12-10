-- ============================================================
-- AICIT Platform – V21: Ensure AICIT job listings exist
--
-- V19 may not have inserted the rows (WHERE NOT EXISTS guard may
-- have fired against rows with a different company name variant,
-- or V19 ran while the :: cast bug was still present and failed).
-- V20 UPDATE found nothing to update.
--
-- Strategy: delete any existing rows whose title matches the three
-- AICIT jobs (regardless of company name or status), then do a
-- clean INSERT of all three with the final approved content.
-- This is safe — the jobs have never been published and have zero
-- applications, so deleting and re-inserting is lossless.
-- ============================================================

DELETE FROM jobs
WHERE title IN (
    'Institute Relationship Executive',
    'Business Development & Marketing Executive',
    'Java Backend Software Engineer'
);

-- ── 1. Institute Relationship Executive ──────────────────────
INSERT INTO jobs (
    title, company_name, category_id,
    job_type, experience_level,
    qualification, skills_required,
    description, responsibilities, benefits,
    status, is_featured, view_count, application_count,
    created_at, updated_at
)
VALUES (
    'Institute Relationship Executive',
    'All India Council for Information Technology (AICIT)',
    (SELECT id FROM job_categories WHERE slug = 'telecalling' LIMIT 1),
    'FULL_TIME',
    'FRESHER',
    '12th Pass or Graduate in any stream. Freshers are welcome.',
    'Communication skills, Hindi, Marathi, Basic English, Convincing skills, Basic computer knowledge',
    E'Department: Customer Relations & Institute Partnerships\n\nWe are looking for an enthusiastic and confident individual to connect with computer training institutes, introduce AICIT''s certification services and develop long-term professional relationships.\n\nThis is a field-oriented role that requires strong communication skills, the ability to explain professional services clearly and a sincere interest in building the AICIT partner institute network.',
    E'• Communicate with institute owners through calls and WhatsApp\n• Explain AICIT services, benefits and partnership opportunities\n• Handle institute enquiries and conduct regular follow-ups\n• Assist institutes with registration and onboarding\n• Maintain professional relationships with partner institutes',
    E'• Competitive salary (configured by admin before publishing)\n• Performance-based incentives\n• Travel allowance\n• Training and onboarding support from the AICIT team\n• Career growth in a growing national organization',
    'DRAFT', FALSE, 0, 0,
    NOW(), NOW()
);

-- ── 2. Business Development & Marketing Executive ────────────
INSERT INTO jobs (
    title, company_name, category_id,
    job_type, experience_level,
    qualification, skills_required,
    description, responsibilities, benefits,
    status, is_featured, view_count, application_count,
    created_at, updated_at
)
VALUES (
    'Business Development & Marketing Executive',
    'All India Council for Information Technology (AICIT)',
    (SELECT id FROM job_categories WHERE slug = 'digital-marketing' LIMIT 1),
    'FULL_TIME',
    'FRESHER',
    'Graduate in any stream. Marketing or Business background preferred. Freshers are welcome.',
    'Marketing, Negotiation, Communication, Presentation, Digital marketing, Social media, Interpersonal skills, Problem-solving',
    E'Department: Sales, Marketing & Business Development\n\nWe are looking for a motivated individual to expand AICIT''s institute network, develop marketing strategies and drive organizational growth through new business partnerships.\n\nYou will work directly on lead generation, partner outreach and marketing campaign execution — playing a key role in growing AICIT''s presence across India.',
    E'• Identify and approach potential partner institutes\n• Promote AICIT certification and educational services\n• Generate leads and convert them into business partnerships\n• Plan digital and offline marketing campaigns\n• Develop strategies to increase brand awareness\n• Maintain business development reports',
    E'• Competitive salary (configured by admin before publishing)\n• Performance incentives on new partnerships\n• Marketing budget for campaigns\n• Training, tools and support from the central AICIT team\n• Fast-track career growth in a scaling organization',
    'DRAFT', FALSE, 0, 0,
    NOW(), NOW()
);

-- ── 3. Java Backend Software Engineer ────────────────────────
INSERT INTO jobs (
    title, company_name, category_id,
    job_type, experience_level,
    qualification, skills_required,
    description, responsibilities, benefits,
    status, is_featured, view_count, application_count,
    created_at, updated_at
)
VALUES (
    'Java Backend Software Engineer',
    'All India Council for Information Technology (AICIT)',
    (SELECT id FROM job_categories WHERE slug = 'software-development' LIMIT 1),
    'FULL_TIME',
    'FRESHER',
    'B.E. / B.Tech / MCA / BCA in Computer Science or related field. Freshers with strong technical knowledge are welcome.',
    'Core Java, OOP, Spring Boot, REST APIs, Hibernate/JPA, MySQL, Spring Security, JWT, Git, Maven, Postman',
    E'Department: Information Technology & Software Development\n\nWe are looking for a passionate Java Backend Software Engineer to develop, maintain and improve AICIT''s digital platforms, backend services and automation systems.\n\nYou will work on a live production platform used by institutes across India — building clean, scalable Java services, integrating APIs and collaborating with the team on new features and improvements.',
    E'• Develop scalable backend applications using Java and Spring Boot\n• Design and integrate REST APIs\n• Manage databases and optimize queries\n• Implement secure authentication and authorization\n• Debug application issues and improve performance\n• Develop new features and business automation solutions',
    E'• Competitive salary based on skills (configured by admin before publishing)\n• Remote-friendly working arrangement\n• Work on a real, live product used by institutes across India\n• Fast-paced, collaborative environment\n• Learning budget and access to technical resources',
    'DRAFT', FALSE, 0, 0,
    NOW(), NOW()
);
