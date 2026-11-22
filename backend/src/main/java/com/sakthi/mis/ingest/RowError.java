package com.sakthi.mis.ingest;

/** Thrown while validating a single row; the message is shown to the officer in the error report. */
class RowError extends RuntimeException {
    RowError(String message) { super(message); }
}
