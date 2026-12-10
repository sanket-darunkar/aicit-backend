-- ============================================================
-- AICIT Platform – V20: Update AICIT job listing descriptions
-- Updates the three DRAFT jobs inserted by V19 with professional
-- descriptions, correct categories, skills and eligibility.
-- Company name normalised to the official AICIT full name.
-- All three remain DRAFT — admin configures salary / location /
-- deadline / vacancies / employment type before publishing.
-- Idempotent: UPDATE WHERE title + company_name match.
-- ============================================================

-- ── 1. Institute Relationship Executive ──────────────────────
UPDATE jobs SET
    company_name      = 'All India Council for Information Technology (AICIT)',
    category_id       = (SELECT id FROM job_categories WHERE slug = 'telecalling'   LIMIT 1),
    job_type          = 'FULL_TIME',
    experience_level  = 'FRESHER',
    qualification     = '12th Pass or Graduate in any stream. Freshers are welcome.',
    skills_required   = 'Communication skills, Hindi, Marathi, Basic English, Convincing skills, Basic computer knowledge',
    description       = E'Department: Customer Relations & Institute Partnerships\n\nWe are looking for an enthusiastic and confident individual to connect with computer training institutes, introduce AICIT''s certification services and develop long-term professional relationships.\n\nThis is a field-oriented role that requires strong communication skills, the ability to explain professional services clearly and a sincere interest in building the AICIT partner institute network.',
    responsibilities  = E'• Communicate with institute owners through calls and WhatsApp\n• Explain AICIT services, benefits and partnership opportunities\n• Handle institute enquiries and conduct regular follow-ups\n• Assist institutes with registration and onboarding\n• Maintain professional relationships with partner institutes',
    benefits          = E'• Competitive salary (configured by admin before publishing)\n• Performance-based incentives\n• Travel allowance\n• Training and onboarding support from the AICIT team\n• Career growth in a growing national organization',
    updated_at        = NOW()
WHERE title        = 'Institute Relationship Executive'
  AND company_name IN (
      'AICIT – All India Council for Information Technology',
      'All India Council for Information Technology (AICIT)'
  );

-- ── 2. Business Development & Marketing Executive ────────────
UPDATE jobs SET
    company_name      = 'All India Council for Information Technology (AICIT)',
    category_id       = (SELECT id FROM job_categories WHERE slug = 'digital-marketing' LIMIT 1),
    job_type          = 'FULL_TIME',
    experience_level  = 'FRESHER',
    qualification     = 'Graduate in any stream. Marketing or Business background preferred. Freshers are welcome.',
    skills_required   = 'Marketing, Negotiation, Communication, Presentation, Digital marketing, Social media, Interpersonal skills, Problem-solving',
    description       = E'Department: Sales, Marketing & Business Development\n\nWe are looking for a motivated individual to expand AICIT''s institute network, develop marketing strategies and drive organizational growth through new business partnerships.\n\nYou will work directly on lead generation, partner outreach and marketing campaign execution — playing a key role in growing AICIT''s presence across India.',
    responsibilities  = E'• Identify and approach potential partner institutes\n• Promote AICIT certification and educational services\n• Generate leads and convert them into business partnerships\n• Plan digital and offline marketing campaigns\n• Develop strategies to increase brand awareness\n• Maintain business development reports',
    benefits          = E'• Competitive salary (configured by admin before publishing)\n• Performance incentives on new partnerships\n• Marketing budget for campaigns\n• Training, tools and support from the central AICIT team\n• Fast-track career growth in a scaling organization',
    updated_at        = NOW()
WHERE title        = 'Business Development & Marketing Executive'
  AND company_name IN (
      'AICIT – All India Council for Information Technology',
      'All India Council for Information Technology (AICIT)'
  );

-- ── 3. Java Backend Software Engineer ────────────────────────
UPDATE jobs SET
    company_name      = 'All India Council for Information Technology (AICIT)',
    category_id       = (SELECT id FROM job_categories WHERE slug = 'software-development' LIMIT 1),
    job_type          = 'FULL_TIME',
    experience_level  = 'FRESHER',
    qualification     = 'B.E. / B.Tech / MCA / BCA in Computer Science or related field. Freshers with strong technical knowledge are welcome.',
    skills_required   = 'Core Java, OOP, Spring Boot, REST APIs, Hibernate/JPA, MySQL, Spring Security, JWT, Git, Maven, Postman',
    description       = E'Department: Information Technology & Software Development\n\nWe are looking for a passionate Java Backend Software Engineer to develop, maintain and improve AICIT''s digital platforms, backend services and automation systems.\n\nYou will work on a live production platform used by institutes across India — building clean, scalable Java services, integrating APIs and collaborating with the team on new features and improvements.',
    responsibilities  = E'• Develop scalable backend applications using Java and Spring Boot\n• Design and integrate REST APIs\n• Manage databases and optimize queries\n• Implement secure authentication and authorization\n• Debug application issues and improve performance\n• Develop new features and business automation solutions',
    benefits          = E'• Competitive salary based on skills (configured by admin before publishing)\n• Remote-friendly working arrangement\n• Work on a real, live product used by institutes across India\n• Fast-paced, collaborative environment\n• Learning budget and access to technical resources',
    updated_at        = NOW()
WHERE title        = 'Java Backend Software Engineer'
  AND company_name IN (
      'AICIT – All India Council for Information Technology',
      'All India Council for Information Technology (AICIT)'
  );
