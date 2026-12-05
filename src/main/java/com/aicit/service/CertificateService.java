package com.aicit.service;

import com.aicit.dto.request.CertificateActionRequest;
import com.aicit.dto.request.CertificateRequestDto;
import com.aicit.dto.response.CertificateResponse;
import com.aicit.dto.response.PagedResponse;

public interface CertificateService {
    // Institute
    CertificateResponse requestCertificate(Long instituteId, CertificateRequestDto req);
    PagedResponse<CertificateResponse> listByInstitute(Long instituteId, String status, int page, int size);
    CertificateResponse getByInstitute(Long instituteId, Long certId);
    // NOTE: institute-facing PDF download/preview removed (offline certificate
    // delivery model). Records stay visible and verifiable; physical hard copies
    // are issued by AICIT offline. Admin-only on-demand PDF generation is kept below.
    // Admin
    PagedResponse<CertificateResponse> listAll(String status, String search, int page, int size);
    CertificateResponse adminGet(Long certId);
    CertificateResponse approve(Long certId, Long adminId, CertificateActionRequest req);
    CertificateResponse reject(Long certId, Long adminId, CertificateActionRequest req);
    CertificateResponse revoke(Long certId, Long adminId, CertificateActionRequest req);
    byte[] adminDownloadPdf(Long certId);

    /**
     * Renders an ISSUED certificate as a PNG image (admin-scoped, no institute check).
     * Returns null when the certificate is not yet ISSUED — callers should return HTTP 204.
     */
    byte[] adminPreviewImage(Long certId);

    /**
     * Force-regenerates the PDF for an ISSUED certificate using the current
     * template/layout code, overwriting any previously stored PDF bytes.
     * Use this to refresh certificates after a template or positioning change.
     */
    CertificateResponse regeneratePdf(Long certId, Long adminId);

    /** Photo of the student linked to a certificate, in its stored format. Null when none. */
    StudentService.PhotoWithMime adminGetStudentPhoto(Long certId);

    /** 128px JPEG thumbnail of the student linked to a certificate. Null when none. */
    byte[] adminGetStudentPhotoThumbnail(Long certId);
}
