package com.aicit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Email notification service.
 *
 * <p>Transport selection:
 * <ul>
 *   <li>If {@code BREVO_API_KEY} is set → send via Brevo HTTPS API (port 443).
 *       This is required on hosts like Render that block outbound SMTP ports.</li>
 *   <li>Otherwise → fall back to SMTP via {@link JavaMailSender}
 *       (works locally where SMTP is not blocked).</li>
 * </ul>
 *
 * Controlled by {@code app.mail.enabled} — set to false to disable sending.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${app.mail.from:info@aicit.org.in}")
    private String fromAddress;

    // Display name for the From sender
    @Value("${app.mail.from-name:AICIT}")
    private String fromName;

    // Raw value of app.frontend.url. This property is ALSO used for CORS, where
    // it may legitimately be a comma-separated list of origins
    // (e.g. "https://aicit.org.in,https://www.aicit.org.in"). For email links we
    // need ONE clean base URL, so the raw value is normalized in init() below.
    @Value("${app.frontend.url:https://aicit.org.in}")
    private String frontendUrlRaw;

    // Normalized single base URL used to build all email links (portal, verify).
    // Derived from frontendUrlRaw: first entry if a list, no trailing slash.
    private String frontendUrl;

    // Absolute, internet-reachable logo URL for the email header. Email clients
    // cannot load relative paths, so this must be a full https URL. Falls back
    // to a text wordmark if the image fails to load.
    @Value("${app.mail.logo-url:https://aicit.org.in/logos/AICIT-logo.png}")
    private String logoUrl;

    // ── Brevo HTTP API (works on Render — SMTP ports are blocked there) ──
    @Value("${brevo.api-key:}")
    private String brevoApiKey;

    // SMTP credentials — only used to detect misconfiguration at startup
    // (never logged). When SMTP is the active transport but the password is
    // blank, delivery will silently fail, so we warn loudly instead.
    @Value("${spring.mail.password:}")
    private String smtpPassword;

    @Value("${spring.mail.host:}")
    private String smtpHost;

    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Startup self-check. Logs the resolved mail configuration — WITHOUT ever
     * printing secrets — so delivery problems can be diagnosed from the boot
     * log alone. This is the first thing to check when "emails aren't arriving".
     */
    @jakarta.annotation.PostConstruct
    void logMailConfig() {
        // Normalize the frontend base URL for email links. app.frontend.url may
        // be a comma-separated CORS origin list; take the first entry and strip
        // any trailing slash so links render as e.g.
        // "https://aicit.org.in/institute/login" (not a concatenated list).
        this.frontendUrl = normalizeBaseUrl(frontendUrlRaw);
        log.info("Email link base URL resolved to: {}", frontendUrl);

        if (!mailEnabled) {
            log.warn("MAIL DISABLED (app.mail.enabled=false). No emails will be sent. " +
                    "Set MAIL_ENABLED=true to enable delivery.");
            return;
        }
        boolean brevo = brevoApiKey != null && !brevoApiKey.isBlank();
        if (brevo) {
            log.info("MAIL ENABLED — transport=BREVO (HTTPS API). from='{}' <{}>. " +
                    "Ensure this sender/domain is VERIFIED in Brevo or messages will be rejected.",
                    fromName, fromAddress);
        } else {
            log.info("MAIL ENABLED — transport=SMTP host={}:{} user={}. ",
                    smtpHost, "(port from spring.mail.port)", fromAddress);
            if (smtpPassword == null || smtpPassword.isBlank()) {
                log.error("SMTP password is EMPTY — authentication will fail and no mail will be delivered. " +
                        "Set MAIL_PASSWORD, or configure BREVO_API_KEY to use the Brevo HTTPS API instead.");
            }
            log.warn("SMTP transport selected. On hosts that block outbound SMTP ports (e.g. Render), " +
                    "delivery will time out. Set BREVO_API_KEY to switch to the HTTPS API (port 443).");
        }
    }

    // ── Institute approval ────────────────────────────────────

    @Async
    public void sendInstituteApprovalEmail(String toEmail, String instituteName,
                                            String contactName, String tempPassword) {
        String subject = "AICIT – Your Institute Has Been Approved! 🎉";
        String body = String.format("""
                ╔══════════════════════════════════════════════════╗
                          ALL INDIA COUNCIL FOR INFORMATION TECHNOLOGY
                                     AICIT Platform
                ╚══════════════════════════════════════════════════╝

                Dear %s,

                Congratulations! Your institute "%s" has been approved
                and is now an authorised AICIT partner institute.

                ──────────────────────────────────────────────────
                  YOUR LOGIN CREDENTIALS
                ──────────────────────────────────────────────────
                  Portal URL : %s/institute/login
                  Email      : %s
                  Password   : %s
                ──────────────────────────────────────────────────

                ⚠️  IMPORTANT: Please change your password immediately
                    after your first login.

                NEXT STEPS:
                  1. Log in to the Institute Portal
                  2. Add your students
                  3. Submit certificate requests
                  4. Track certificate records and verification

                ──────────────────────────────────────────────────
                  Need help? Contact us at info@aicit.org.in
                  Phone: +91 8888723485
                ──────────────────────────────────────────────────

                Best regards,
                AICIT Team
                All India Council for Information Technology
                %s | info@aicit.org.in | +91 8888723485
                """,
                contactName, instituteName, frontendUrl, toEmail, tempPassword, frontendUrl);

        String loginUrl = frontendUrl + "/institute/login";
        String inner =
              "<p>Dear <strong>" + esc(contactName) + "</strong>,</p>"
            + "<p>Congratulations! Your institute <strong>" + esc(instituteName) + "</strong> "
            + "has been approved and is now an authorised AICIT partner institute.</p>"
            + infoPanel(new String[][]{
                  {"Portal URL", "<a href=\"" + esc(loginUrl) + "\" style=\"color:" + NAVY + ";\">" + esc(loginUrl) + "</a>"},
                  {"Email",      esc(toEmail)},
                  {"Password",   esc(tempPassword)},
              })
            + "<p style=\"color:#b45309;\">&#9888; Please change your password immediately after your first login.</p>"
            + primaryButton("Log in to Portal", loginUrl)
            + "<p style=\"margin:12px 0 4px;color:" + NAVY + ";font-weight:bold;\">Next steps</p>"
            + "<ol style=\"margin:0 0 0 18px;padding:0;color:" + INK + ";\">"
            + "<li>Log in to the Institute Portal</li><li>Add your students</li>"
            + "<li>Submit certificate requests</li><li>Track certificate records and verification</li></ol>";

        send(toEmail, subject, body, htmlShell("Your Institute Has Been Approved", inner));
    }

    @Async
    public void sendInstituteRejectionEmail(String toEmail, String instituteName,
                                             String contactName, String reason) {
        String subject = "AICIT – Institute Application Update";
        String body = String.format("""
                Dear %s,
                
                Thank you for applying to join the AICIT platform.
                
                After reviewing your application for "%s", we regret to inform you that
                your application could not be approved at this time.
                
                Reason: %s
                
                You may submit a new application after addressing the above.
                For further assistance, please contact info@aicit.org.in.
                
                Best regards,
                AICIT Team
                """,
                contactName, instituteName,
                (reason != null && !reason.isBlank()) ? reason : "Please contact us for details.");

        String reasonText = (reason != null && !reason.isBlank()) ? reason : "Please contact us for details.";
        String inner =
              "<p>Dear <strong>" + esc(contactName) + "</strong>,</p>"
            + "<p>Thank you for applying to join the AICIT platform.</p>"
            + "<p>After reviewing your application for <strong>" + esc(instituteName) + "</strong>, "
            + "we regret to inform you that it could not be approved at this time.</p>"
            + infoPanel(new String[][]{ {"Reason", esc(reasonText)} })
            + "<p>You may submit a new application after addressing the above. "
            + "For assistance, contact <a href=\"mailto:info@aicit.org.in\" style=\"color:" + NAVY + ";\">info@aicit.org.in</a>.</p>";

        send(toEmail, subject, body, htmlShell("Institute Application Update", inner));
    }

    @Async
    public void sendPasswordResetEmail(String toEmail, String contactName,
                                        String instituteName, String newPassword) {
        String subject = "AICIT – Your Password Has Been Reset";
        String body = String.format("""
                ╔══════════════════════════════════════════════════╗
                          ALL INDIA COUNCIL FOR INFORMATION TECHNOLOGY
                                     AICIT Platform
                ╚══════════════════════════════════════════════════╝

                Dear %s,

                Your AICIT Institute Portal password for "%s" has been reset.

                ──────────────────────────────────────────────────
                  Portal URL    : %s/institute/login
                  Email         : %s
                  New Password  : %s
                ──────────────────────────────────────────────────

                ⚠️  Please log in and change your password immediately.

                ──────────────────────────────────────────────────
                  Need help? Contact us at info@aicit.org.in
                  Phone: +91 8888723485
                ──────────────────────────────────────────────────

                Best regards,
                AICIT Team
                All India Council for Information Technology
                %s | info@aicit.org.in | +91 8888723485
                """,
                contactName, instituteName, frontendUrl, toEmail, newPassword, frontendUrl);

        String loginUrl = frontendUrl + "/institute/login";
        String inner =
              "<p>Dear <strong>" + esc(contactName) + "</strong>,</p>"
            + "<p>Your AICIT Institute Portal password for "
            + "<strong>" + esc(instituteName) + "</strong> has been reset.</p>"
            + infoPanel(new String[][]{
                  {"Portal URL",   "<a href=\"" + esc(loginUrl) + "\" style=\"color:" + NAVY + ";\">" + esc(loginUrl) + "</a>"},
                  {"Email",        esc(toEmail)},
                  {"New Password", esc(newPassword)},
              })
            + "<p style=\"color:#b45309;\">&#9888; Please log in and change your password immediately.</p>"
            + primaryButton("Log in to Portal", loginUrl)
            + "<p style=\"color:" + MUTED + ";font-size:12px;\">If you did not request this reset, "
            + "contact us at info@aicit.org.in right away.</p>";

        send(toEmail, subject, body, htmlShell("Your Password Has Been Reset", inner));
    }

    @Async
    public void sendCertificateReadyEmail(String toEmail, String contactName,
                                           String instituteName, String studentName,
                                           String certNumber) {
        String subject = "AICIT – Certificate Issued | " + certNumber;
        String verifyUrl = frontendUrl + "/verify/" + certNumber;
        String body = String.format("""
                ╔════════════════════════════════════════════╗
                          ALL INDIA COUNCIL FOR INFORMATION TECHNOLOGY
                                     AICIT Platform
                ╚═══════════════════════════════════════════╝
                Dear %s,

                The certificate application for student "%s" from %s has been
                successfully recorded and the certificate has been issued.
                The physical certificate will be issued by AICIT (offline
                hard copy) — no PDF download is provided.

                ─────────────────────────────────────────────────
                  Certificate Number : %s
                  Student Name       : %s
                  Institute          : %s
                  Verify Online      : %s
                ─────────────────────────────────────────────────

                VERIFICATION:
                This certificate can be verified online at any time using
                the certificate number above:
                  %s
                The certificate record can be viewed in your Institute
                Portal (Certificates section).

                ─────────────────────────────────────────────────
                  Need help? Contact us at info@aicit.org.in
                  Phone: +91 8888723485
                ─────────────────────────────────────────────────

                Best regards,
                AICIT Team
                All India Council for Information Technology
                %s | info@aicit.org.in | +91 8888723485
                """,
                contactName, studentName, instituteName,
                certNumber, studentName, instituteName,
                verifyUrl, verifyUrl, frontendUrl);
        String inner =
              "<p>Dear <strong>" + esc(contactName) + "</strong>,</p>"
            + "<p>The certificate application for student <strong>" + esc(studentName) + "</strong> "
            + "from <strong>" + esc(instituteName) + "</strong> has been successfully recorded. "
            + "The physical certificate will be issued by AICIT. "
            + "This certificate can be verified online using the certificate number.</p>"
            + infoPanel(new String[][]{
                  {"Certificate No.", esc(certNumber)},
                  {"Student Name",    esc(studentName)},
                  {"Institute",       esc(instituteName)},
                  {"Verify Online",   "<a href=\"" + esc(verifyUrl) + "\" style=\"color:" + NAVY + ";\">" + esc(verifyUrl) + "</a>"},
              })
            + "<p>The certificate record is available in your Institute Portal "
            + "(Certificates section). The physical hard copy will be issued by AICIT.</p>"
            + primaryButton("Verify Certificate Online", verifyUrl);
        send(toEmail, subject, body, htmlShell("Certificate Issued", inner));
    }

    /**
     * Bulk/single application confirmation — sent when a batch is created.
     * Carries Application ID, student count, certificate rate, total amount,
     * and the current application status. For large counts the email is a
     * summary with a secure portal link (no student list in the email body).
     */
    @Async
    public void sendBatchApplicationConfirmationEmail(String toEmail, String contactName,
                                                        String instituteName, String batchCode,
                                                        int certificateCount,
                                                        java.math.BigDecimal unitAmount,
                                                        java.math.BigDecimal totalAmount,
                                                        String batchType) {
        String subject = "AICIT – Application Received | " + batchCode;
        String batchesUrl = frontendUrl + "/institute/batches";
        String displayRate = "₹" + unitAmount.toPlainString();
        String displayTotal = "₹" + totalAmount.toPlainString();
        boolean isBulk = "BULK".equalsIgnoreCase(batchType);

        String body = String.format("""
                ╔══════════════════════════════════════════════════╗
                          ALL INDIA COUNCIL FOR INFORMATION TECHNOLOGY
                                     AICIT Platform
                ╚══════════════════════════════════════════════════╝
                Dear %s,

                Your %s certificate application has been received and is now
                awaiting payment.

                ─────────────────────────────────────────────────
                  Application ID        : %s
                  Certificates          : %d
                  Rate per certificate  : %s
                  Total Amount          : %s
                  Application Status    : Awaiting payment
                ─────────────────────────────────────────────────

                NEXT STEP — PAYMENT
                Complete the UPI payment for the total amount, then submit
                your UTR / transaction reference in the Institute Portal:
                  %s

                The individual student records for this application can be
                reviewed in your Institute Portal (Batches section).

                ─────────────────────────────────────────────────
                  Need help? Contact us at info@aicit.org.in
                  Phone: +91 8888723485
                ─────────────────────────────────────────────────

                Best regards,
                AICIT Team
                """,
                contactName,
                isBulk ? "bulk" : "single",
                batchCode, certificateCount, displayRate, displayTotal,
                batchesUrl);

        String inner =
              "<p>Dear <strong>" + esc(contactName) + "</strong>,</p>"
            + "<p>Your <strong>" + (isBulk ? "bulk" : "single") + " certificate application</strong> "
            + "for <strong>" + esc(instituteName) + "</strong> has been received and is now "
            + "awaiting payment.</p>"
            + infoPanel(new String[][]{
                  {"Application ID",      esc(batchCode)},
                  {"Certificates",        String.valueOf(certificateCount)},
                  {"Rate per certificate", esc(displayRate)},
                  {"Total Amount",        esc(displayTotal)},
                  {"Application Status",  "Awaiting payment"},
              })
            + "<p style=\"margin:12px 0 4px;color:" + NAVY + ";font-weight:bold;\">Next step — payment</p>"
            + "<p style=\"margin:0;\">Complete the UPI payment for the total amount, then submit your "
            + "UTR / transaction reference in the Institute Portal. "
            + (certificateCount > 20
                ? "Because this application contains " + certificateCount
                  + " certificates, the individual student records are available in the portal "
                  + "via the secure link below rather than in this email."
                : "You can review the individual student records in the portal.")
            + "</p>"
            + primaryButton("Open Your Applications", batchesUrl)
            + "<p style=\"color:" + MUTED + ";font-size:12px;\">If you did not submit this application, "
            + "contact us at info@aicit.org.in immediately.</p>";

        send(toEmail, subject, body, htmlShell("Application Received", inner));
    }

    /**
     * Payment confirmation — sent ONLY after an admin verifies the payment
     * (batch paymentStatus == PAID). Carries the UTR/transaction ID, the
     * total amount paid, and the payment status.
     */
    @Async
    public void sendPaymentConfirmationEmail(String toEmail, String contactName,
                                               String instituteName, String batchCode,
                                               String utrNumber,
                                               java.math.BigDecimal totalAmount) {
        String subject = "AICIT – Payment Confirmed | " + batchCode;
        String batchesUrl = frontendUrl + "/institute/batches";
        String displayTotal = "₹" + totalAmount.toPlainString();
        String paidAtStr = java.time.format.DateTimeFormatter
                .ofPattern("dd MMM yyyy, hh:mm a").format(java.time.LocalDateTime.now());

        String body = String.format("""
                ╔══════════════════════════════════════════════════╗
                          ALL INDIA COUNCIL FOR INFORMATION TECHNOLOGY
                                     AICIT Platform
                ╚══════════════════════════════════════════════════╝
                Dear %s,

                Your payment for certificate application %s has been
                verified and confirmed. Thank you!

                ─────────────────────────────────────────────────
                  Application ID      : %s
                  Transaction ID (UTR): %s
                  Total Amount Paid   : %s
                  Payment Status      : CONFIRMED
                  Verified On         : %s
                ─────────────────────────────────────────────────

                WHAT HAPPENS NEXT
                AICIT will now prepare your certificates. You can track the
                application status in the Institute Portal:
                  %s

                ─────────────────────────────────────────────────
                  Need help? Contact us at info@aicit.org.in
                  Phone: +91 8888723485
                ─────────────────────────────────────────────────

                Best regards,
                AICIT Team
                """,
                contactName, batchCode, batchCode, utrNumber,
                displayTotal, paidAtStr, batchesUrl);

        String inner =
              "<p>Dear <strong>" + esc(contactName) + "</strong>,</p>"
            + "<p>Your payment for certificate application "
            + "<strong>" + esc(batchCode) + "</strong> has been verified and confirmed. "
            + "Thank you!</p>"
            + infoPanel(new String[][]{
                  {"Application ID",       esc(batchCode)},
                  {"Transaction ID (UTR)", esc(utrNumber)},
                  {"Total Amount Paid",    esc(displayTotal)},
                  {"Payment Status",       "<span style=\"color:#15803d;font-weight:bold;\">&#10003; CONFIRMED</span>"},
                  {"Verified On",          esc(paidAtStr)},
              })
            + "<p style=\"margin:12px 0 4px;color:" + NAVY + ";font-weight:bold;\">What happens next</p>"
            + "<p style=\"margin:0;\">AICIT will now prepare your certificates. "
            + "You can track the application status in the Institute Portal.</p>"
            + primaryButton("Track Your Application", batchesUrl)
            + "<p style=\"color:" + MUTED + ";font-size:12px;\">Keep this email for your records. "
            + "The UTR above is your proof of payment.</p>";

        send(toEmail, subject, body, htmlShell("Payment Confirmed", inner));
    }

    /**
     * Admin notification — sent to every admin user when a new (bulk or
     * single) certificate application is created. Includes a link to review
     * the application and all its student records in the admin console.
     */
    @Async
    public void sendAdminBatchNotification(String adminEmail,
                                            String instituteName, String batchCode,
                                            int certificateCount,
                                            java.math.BigDecimal unitAmount,
                                            java.math.BigDecimal totalAmount,
                                            String batchType) {
        String subject = "AICIT Admin – New " + ("BULK".equalsIgnoreCase(batchType) ? "Bulk" : "Single")
                + " Application | " + batchCode + " (" + certificateCount + " certs)";
        String adminBatchesUrl = frontendUrl + "/admin/batches";
        String displayRate = "₹" + unitAmount.toPlainString();
        String displayTotal = "₹" + totalAmount.toPlainString();

        String body = String.format("""
                New certificate application submitted.

                Institute            : %s
                Application ID       : %s
                Type                 : %s
                Certificates         : %d
                Rate per certificate : %s
                Total Amount         : %s

                Review the application and its student records:
                  %s

                — AICIT Platform (automated notification)
                """,
                instituteName, batchCode,
                "BULK".equalsIgnoreCase(batchType) ? "Bulk" : "Single",
                certificateCount, displayRate, displayTotal, adminBatchesUrl);

        String inner =
              "<p>A new certificate application has been submitted.</p>"
            + infoPanel(new String[][]{
                  {"Institute",            esc(instituteName)},
                  {"Application ID",       esc(batchCode)},
                  {"Type",                "BULK".equalsIgnoreCase(batchType) ? "Bulk" : "Single"},
                  {"Certificates",        String.valueOf(certificateCount)},
                  {"Rate per certificate", esc(displayRate)},
                  {"Total Amount",        esc(displayTotal)},
              })
            + "<p style=\"margin:0;\">Review the application and all its student records in the "
            + "admin console:</p>"
            + primaryButton("Open Admin Console", adminBatchesUrl);

        send(adminEmail, subject, body, htmlShell("New Certificate Application", inner));
    }

    /**
     * Batch-processed notification — sent when an admin processes a batch and
     * all its certificates are issued. Replaces the old hack of stuffing the
     * batch code into the single-cert email's studentName parameter.
     */
    @Async
    public void sendBatchCertificatesReadyEmail(String toEmail, String contactName,
                                                 String instituteName, String batchCode,
                                                 int certificateCount) {
        String subject = "AICIT – Certificates Issued | " + batchCode;
        String batchesUrl = frontendUrl + "/institute/batches";

        String body = String.format("""
                Dear %s,

                All %d certificates from application %s have been issued.
                The physical certificates will be prepared by AICIT.

                Each certificate can be verified online using its
                certificate number (see Institute Portal).

                Application: %s
                Portal: %s

                Best regards,
                AICIT Team
                """,
                contactName, certificateCount, batchCode, batchCode, batchesUrl);

        String inner =
              "<p>Dear <strong>" + esc(contactName) + "</strong>,</p>"
            + "<p>All <strong>" + certificateCount + "</strong> certificates from application "
            + "<strong>" + esc(batchCode) + "</strong> for <strong>" + esc(instituteName) + "</strong> "
            + "have been issued. The physical certificates will be prepared by AICIT.</p>"
            + infoPanel(new String[][]{
                  {"Application",   esc(batchCode)},
                  {"Certificates", String.valueOf(certificateCount)},
                  {"Status",       "<span style=\"color:#15803d;font-weight:bold;\">&#10003; Issued</span>"},
              })
            + "<p style=\"margin:0;\">Each certificate can be verified online using its certificate "
            + "number, which you can view in the Institute Portal (Certificates section).</p>"
            + primaryButton("View Your Certificates", batchesUrl);

        send(toEmail, subject, body, htmlShell("Certificates Issued", inner));
    }

    // ── HTML email building ───────────────────────────────────
    // Email clients strip <style>/classes and don't support flex/grid, so every
    // style here is INLINE and the layout is table-based. Palette: deep navy
    // (#0b1b40) + gold (#c9a24a) + ivory (#fbf7ec) to match AICIT branding.

    private static final String NAVY  = "#0b1b40";
    private static final String GOLD  = "#c9a24a";
    private static final String IVORY = "#fbf7ec";
    private static final String INK   = "#1f2937";
    private static final String MUTED = "#6b7280";

    /**
     * Reduce a possibly comma-separated origin list to a single clean base URL
     * for building links: first entry, trimmed, trailing slash removed. Falls
     * back to the production site if the value is blank.
     */
    static String normalizeBaseUrl(String raw) {
        String v = (raw == null) ? "" : raw.trim();
        if (v.isEmpty()) return "https://aicit.org.in";
        int comma = v.indexOf(',');
        if (comma >= 0) v = v.substring(0, comma).trim();
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        return v.isEmpty() ? "https://aicit.org.in" : v;
    }

    /** HTML-escape a dynamic value so names/reasons can't break the markup. */
    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    /**
     * Wrap inner content in the branded AICIT email shell (header with logo,
     * gold rule, ivory card, footer). Fully inline-styled + table-based so it
     * renders consistently in Gmail / Outlook / Apple Mail.
     */
    private String htmlShell(String title, String innerHtml) {
        return ""
            + "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"></head>"
            + "<body style=\"margin:0;padding:0;background:#eef1f6;"
            + "font-family:Arial,Helvetica,sans-serif;color:" + INK + ";\">"
            + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" "
            + "style=\"background:#eef1f6;padding:24px 12px;\"><tr><td align=\"center\">"
            + "<table role=\"presentation\" width=\"600\" cellpadding=\"0\" cellspacing=\"0\" "
            + "style=\"width:600px;max-width:100%;background:#ffffff;border-radius:10px;"
            + "overflow:hidden;border:1px solid #e5e7eb;\">"

            // Header band (navy + gold)
            + "<tr><td style=\"background:" + NAVY + ";padding:22px 28px;\">"
            + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr>"
            + "<td align=\"left\" style=\"vertical-align:middle;\">"
            + "<img src=\"" + esc(logoUrl) + "\" alt=\"AICIT\" height=\"46\" "
            + "style=\"display:block;border:0;outline:none;height:46px;\">"
            + "</td><td align=\"right\" style=\"vertical-align:middle;\">"
            + "<div style=\"color:#ffffff;font-size:16px;font-weight:bold;letter-spacing:1px;\">AICIT</div>"
            + "<div style=\"color:" + GOLD + ";font-size:10px;letter-spacing:1px;\">"
            + "INFORMATION TECHNOLOGY</div>"
            + "</td></tr></table></td></tr>"
            // gold rule
            + "<tr><td style=\"height:4px;background:" + GOLD + ";font-size:0;line-height:0;\">&nbsp;</td></tr>"
            // org name strip
            + "<tr><td style=\"padding:16px 28px 0;text-align:center;\">"
            + "<div style=\"color:" + NAVY + ";font-size:14px;font-weight:bold;\">"
            + "ALL INDIA COUNCIL FOR INFORMATION TECHNOLOGY</div>"
            + "<div style=\"color:" + MUTED + ";font-size:11px;\">AICIT Platform</div></td></tr>"

            // Title
            + "<tr><td style=\"padding:18px 28px 0;\">"
            + "<h1 style=\"margin:0;color:" + NAVY + ";font-size:20px;\">" + esc(title) + "</h1></td></tr>"

            // Body content
            + "<tr><td style=\"padding:12px 28px 24px;font-size:14px;line-height:1.6;color:" + INK + ";\">"
            + innerHtml
            + "</td></tr>"

            // Footer
            + "<tr><td style=\"background:" + IVORY + ";border-top:1px solid #eadfc0;"
            + "padding:16px 28px;font-size:12px;color:" + MUTED + ";text-align:center;\">"
            + "Need help? <a href=\"mailto:info@aicit.org.in\" style=\"color:" + NAVY + ";\">info@aicit.org.in</a>"
            + " &nbsp;|&nbsp; +91 8888723485<br>"
            + "<span style=\"color:#9ca3af;\">All India Council for Information Technology</span>"
            + "</td></tr>"

            + "</table></td></tr></table></body></html>";
    }

    /** A gold-bordered info panel (label/value rows) used for credentials etc. */
    private String infoPanel(String[][] rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" "
                + "style=\"background:" + IVORY + ";border:1px solid " + GOLD + ";"
                + "border-radius:8px;margin:14px 0;\"><tr><td style=\"padding:14px 16px;\">");
        for (String[] r : rows) {
            sb.append("<div style=\"padding:4px 0;\">")
              .append("<span style=\"display:inline-block;min-width:130px;color:" + MUTED
                      + ";font-size:12px;\">").append(esc(r[0])).append("</span>")
              .append("<span style=\"color:" + NAVY + ";font-weight:bold;font-size:14px;\">")
              .append(r[1]).append("</span></div>");   // r[1] may contain safe HTML (links)
        }
        sb.append("</td></tr></table>");
        return sb.toString();
    }

    private String primaryButton(String label, String href) {
        return "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:16px 0;\">"
             + "<tr><td style=\"background:" + NAVY + ";border-radius:8px;\">"
             + "<a href=\"" + esc(href) + "\" style=\"display:inline-block;padding:12px 26px;"
             + "color:#ffffff;font-size:14px;font-weight:bold;text-decoration:none;\">"
             + esc(label) + "</a></td></tr></table>";
    }

    // ── Internal ──────────────────────────────────────────────

    @Async
    public void sendRawEmail(String to, String subject, String body) {
        send(to, subject, body);
    }

    /**
     * Synchronous diagnostic send used by the admin "test email" endpoint.
     * Returns a human-readable status string describing the transport and
     * outcome — WITHOUT exposing any credentials — so delivery problems can be
     * diagnosed from the admin UI instead of trawling server logs.
     */
    public String sendTest(String to) {
        String subject = "AICIT – Mail Delivery Test";
        String body = "This is a test message from the AICIT platform mail service. "
                + "If you received this, email delivery is working.";

        if (!mailEnabled) {
            return "DISABLED: app.mail.enabled is false. Set MAIL_ENABLED=true to send email.";
        }
        boolean brevo = brevoApiKey != null && !brevoApiKey.isBlank();
        if (brevo) {
            return "BREVO: " + sendViaBrevoReporting(to, subject, body);
        }
        if (smtpPassword == null || smtpPassword.isBlank()) {
            return "SMTP: password not configured (MAIL_PASSWORD empty) — set MAIL_PASSWORD "
                    + "or configure BREVO_API_KEY. No email sent.";
        }
        try {
            sendViaSmtp(to, subject, body);
            return "SMTP: handed to " + smtpHost + ". If not received, the host may block SMTP ports "
                    + "(use BREVO_API_KEY) or credentials/sender may be invalid.";
        } catch (Exception e) {
            return "SMTP: failed — " + e.getMessage();
        }
    }

    private void send(String to, String subject, String body) {
        send(to, subject, body, null);
    }

    /**
     * Core send. {@code html} is optional — when present it is sent as the rich
     * body with {@code body} kept as the plain-text fallback (good for
     * deliverability and text-only clients).
     */
    private void send(String to, String subject, String body, String html) {
        if (!mailEnabled) {
            // NOTE: never log the body — welcome/reset emails contain plaintext passwords.
            log.info("[EMAIL DISABLED] To: {} | Subject: {}", to, subject);
            return;
        }

        // Prefer Brevo HTTP API when a key is configured (required on Render).
        if (brevoApiKey != null && !brevoApiKey.isBlank()) {
            sendViaBrevoReporting(to, subject, body, html);
        } else {
            sendViaSmtp(to, subject, body, html);
        }
    }

    /**
     * Brevo send that returns a status string (used by both the async path and
     * the diagnostic test endpoint). Never includes the API key in the result.
     */
    private String sendViaBrevoReporting(String to, String subject, String body) {
        return sendViaBrevoReporting(to, subject, body, null);
    }

    private String sendViaBrevoReporting(String to, String subject, String body, String html) {
        try {
            Map<String, Object> sender = new LinkedHashMap<>();
            sender.put("name",  fromName);
            sender.put("email", fromAddress);

            Map<String, String> recipient = new LinkedHashMap<>();
            recipient.put("email", to);

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sender", sender);
            payload.put("to", List.of(recipient));
            payload.put("subject", subject);
            payload.put("textContent", body);
            if (html != null && !html.isBlank()) {
                payload.put("htmlContent", html);
            }

            String json = objectMapper.writeValueAsString(payload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BREVO_URL))
                    .timeout(Duration.ofSeconds(15))
                    .header("api-key", brevoApiKey)
                    .header("Content-Type", "application/json")
                    .header("accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Email sent via Brevo to {} — {}", to, subject);
                return "sent (HTTP " + response.statusCode() + ")";
            }
            // Brevo returns a JSON error body (e.g. unverified sender, bad key).
            log.error("Brevo API failed for {} — HTTP {} : {}",
                    to, response.statusCode(), response.body());
            return "FAILED HTTP " + response.statusCode() + " — " + response.body();
        } catch (Exception e) {
            log.error("Failed to send email via Brevo to {}: {}", to, e.getMessage());
            return "ERROR — " + e.getMessage();
        }
    }

    // ── Career Connect email templates ────────────────────────

    /**
     * Sent immediately after a student submits a job application.
     * Includes reference number and next-steps guidance.
     */
    @Async
    public void sendJobApplicationConfirmation(String toEmail, String applicantName,
                                                String jobTitle, String companyName,
                                                String referenceNumber) {
        String subject = "AICIT Career Connect – Application Received | " + referenceNumber;

        String body = String.format("""
                Dear %s,

                Your job application has been received successfully.

                Application Reference : %s
                Position              : %s
                Company / Organisation: %s

                We will review your application and keep you updated on your status.
                If shortlisted, you will be contacted through the email and phone number you provided.

                You can track your application status at any time using your reference number on the AICIT Career Portal.

                Best regards,
                AICIT Career Connect Team
                All India Council for Information Technology
                info@aicit.org.in | +91 8888723485
                """,
                applicantName, referenceNumber, jobTitle, companyName);

        String careerUrl = frontendUrl + "/careers";
        String inner =
              "<p>Dear <strong>" + esc(applicantName) + "</strong>,</p>"
            + "<p>Your job application has been received successfully. "
            + "We will review it and keep you updated at every stage.</p>"
            + infoPanel(new String[][]{
                  {"Reference Number",    "<strong>" + esc(referenceNumber) + "</strong>"},
                  {"Position Applied For", esc(jobTitle)},
                  {"Company / Organisation", esc(companyName)},
                  {"Application Status",   "<span style=\"color:#15803d;font-weight:bold;\">&#10003; Received</span>"},
              })
            + "<p style=\"margin:10px 0 4px;color:" + NAVY + ";font-weight:bold;\">What happens next?</p>"
            + "<ol style=\"margin:0 0 0 18px;padding:0;color:" + INK + ";font-size:14px;\">"
            + "<li>Our team will review your application</li>"
            + "<li>If shortlisted, you will receive a notification at this email address</li>"
            + "<li>You can check your application status anytime using your reference number</li>"
            + "</ol>"
            + "<p style=\"margin:14px 0 4px;color:" + MUTED + ";font-size:12px;\">"
            + "Please save your reference number: <strong>" + esc(referenceNumber) + "</strong></p>"
            + primaryButton("View Career Opportunities", careerUrl);

        send(toEmail, subject, body, htmlShell("Application Received", inner));
    }

    /**
     * Sent when admin updates the application status (shortlisted, interview scheduled, selected, not selected).
     */
    @Async
    public void sendJobApplicationStatusUpdate(String toEmail, String applicantName,
                                                String jobTitle, String companyName,
                                                String referenceNumber,
                                                com.aicit.entity.JobApplication.Status status,
                                                String note) {
        String statusLabel = switch (status) {
            case UNDER_REVIEW        -> "Under Review";
            case SHORTLISTED         -> "Shortlisted";
            case INTERVIEW_SCHEDULED -> "Interview Scheduled";
            case SELECTED            -> "Selected";
            case NOT_SELECTED        -> "Not Selected";
            default                  -> "Updated";
        };

        String subject = "AICIT Career Connect – Application " + statusLabel + " | " + referenceNumber;

        String statusMsg = switch (status) {
            case UNDER_REVIEW        -> "Your application is now under review by the hiring team.";
            case SHORTLISTED         -> "Congratulations! You have been shortlisted for this position. The hiring team will contact you shortly.";
            case INTERVIEW_SCHEDULED -> "Great news! An interview has been scheduled for your application. Please check the note below for details.";
            case SELECTED            -> "Congratulations! You have been selected for this position. The hiring team will be in touch with you shortly.";
            case NOT_SELECTED        -> "Thank you for your interest. After careful review, we regret to inform you that your application was not selected at this time. We encourage you to apply for future opportunities.";
            default                  -> "Your application status has been updated.";
        };

        String body = String.format("""
                Dear %s,

                Your application status has been updated.

                Reference Number : %s
                Position         : %s
                Company          : %s
                New Status       : %s

                %s
                %s

                Best regards,
                AICIT Career Connect Team
                All India Council for Information Technology
                info@aicit.org.in | +91 8888723485
                """,
                applicantName, referenceNumber, jobTitle, companyName,
                statusLabel, statusMsg,
                (note != null && !note.isBlank()) ? "\nNote from Team: " + note : "");

        String statusColor = switch (status) {
            case SHORTLISTED, SELECTED             -> "#15803d";
            case NOT_SELECTED                      -> "#b91c1c";
            case INTERVIEW_SCHEDULED               -> "#1d4ed8";
            default                                -> NAVY;
        };

        String careerUrl = frontendUrl + "/careers";
        String inner =
              "<p>Dear <strong>" + esc(applicantName) + "</strong>,</p>"
            + "<p>Your application status has been updated.</p>"
            + infoPanel(new String[][]{
                  {"Reference Number",    esc(referenceNumber)},
                  {"Position",           esc(jobTitle)},
                  {"Company",            esc(companyName)},
                  {"Status",             "<span style=\"color:" + statusColor + ";font-weight:bold;\">" + esc(statusLabel) + "</span>"},
              })
            + "<p style=\"margin:12px 0;\">" + esc(statusMsg) + "</p>"
            + ((note != null && !note.isBlank())
                ? "<p style=\"background:#f8f9fa;border-left:4px solid " + GOLD + ";padding:10px 14px;"
                  + "margin:10px 0;border-radius:4px;\"><strong>Note from Team:</strong><br>"
                  + esc(note) + "</p>"
                : "")
            + primaryButton("View Career Opportunities", careerUrl);

        send(toEmail, subject, body, htmlShell("Application Status: " + statusLabel, inner));
    }

    /** Send email through SMTP (used in dev / where SMTP ports are open). */
    private void sendViaSmtp(String to, String subject, String body) {
        sendViaSmtp(to, subject, body, null);
    }

    private void sendViaSmtp(String to, String subject, String body, String html) {
        try {
            if (html != null && !html.isBlank()) {
                jakarta.mail.internet.MimeMessage mime = mailSender.createMimeMessage();
                org.springframework.mail.javamail.MimeMessageHelper helper =
                        new org.springframework.mail.javamail.MimeMessageHelper(
                                mime, true, "UTF-8");
                helper.setFrom(fromAddress, fromName);
                helper.setTo(to);
                helper.setSubject(subject);
                helper.setText(body, html);   // text fallback + html
                mailSender.send(mime);
            } else {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(fromAddress);
                msg.setTo(to);
                msg.setSubject(subject);
                msg.setText(body);
                mailSender.send(msg);
            }
            log.info("Email sent via SMTP to {} — {}", to, subject);
        } catch (Exception e) {
            log.error("Failed to send email via SMTP to {}: {}", to, e.getMessage());
        }
    }
}
