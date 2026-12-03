package com.aicit.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Bulk certificate rows submitted directly as JSON (the "Bulk Certificate
 * Entry" table on the frontend). Each row references an EXISTING student by
 * the institute's own student code; `course` is a code or exact course name.
 */
@Getter @Setter @NoArgsConstructor
public class BulkRowsRequest {
    private List<BulkCertificateRow> rows;
}
