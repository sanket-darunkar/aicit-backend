package com.aicit.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Result of creating a bulk batch from JSON rows (Bulk Certificate Entry).
 * Re-validates server-side; valid rows become the batch, invalid rows are
 * reported back so the client can fix and resubmit just those rows.
 */
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class BulkCreateResult {

    private int totalRows;
    private int createdCount;

    /** Rows skipped, with reasons (same shape as CSV validation). Null when none. */
    private List<CsvValidationResponse.InvalidRow> skippedRows;

    /** The created batch (with its certificates). Null when nothing could be created. */
    private BatchResponse batch;
}
