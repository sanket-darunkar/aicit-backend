package com.aicit.service;

import java.io.OutputStream;
import java.util.List;

/**
 * Builds the offline Certificate Preparation Kit for a (single or bulk)
 * certificate application batch:
 *
 * <pre>
 * &lt;batch-code&gt;_Preparation_Kit.zip
 * ├── Student_Details.xlsx     — every field needed to prepare the certificates
 * ├── Missing_Photos.txt       — only when some students have no photo
 * └── Student_Photos/
 *     └── &lt;CertificateNumber|APP-ref&gt;_&lt;Student_Name&gt;.jpg|png
 * </pre>
 *
 * Photo filenames are listed verbatim in the Excel "Photo Filename" column, so
 * the offline operator never has to match photos to students manually.
 */
public interface PreparationKitService {

    /**
     * Streams the kit ZIP to the given output stream. The batch's payment must
     * be verified (PAID) first — the kit is part of the post-payment processing
     * workflow.
     *
     * @throws IllegalStateException when the batch payment is not PAID
     * @throws com.aicit.exception.ResourceNotFoundException when the batch or its
     *         certificates do not exist
     */
    void writeKit(Long batchId, OutputStream out);

    /** Compact certificate-row view for the admin batch review screen. */
    record KitRow(Long certificateId,
                  String certificateNumber,
                  String applicationRef,
                  String studentCode,
                  String studentName,
                  String courseName,
                  String photoFilename,
                  boolean photoAvailable) {}

    /** ZIP file name for the kit, e.g. {@code BATCH-2026-000012_Preparation_Kit.zip}. */
    String kitFilename(Long batchId);

    /** Rows of a batch (photo filename computed exactly as in the kit ZIP). */
    List<KitRow> kitRows(Long batchId);

    /** One downscaled JPEG thumbnail per certificate that has a photo. */
    record Thumb(Long certificateId, String studentCode, String studentName,
                 String base64Jpeg) {}

    /** Lazy-loadable thumbnails for the admin batch review screen. */
    List<Thumb> thumbnails(Long batchId);
}
