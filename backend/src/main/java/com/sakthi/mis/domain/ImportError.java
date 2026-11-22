package com.sakthi.mis.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "import_error")
public class ImportError {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "import_id")
    private Long importId;
    @Column(name = "line_no")
    private int lineNo;
    @Column(name = "raw_line")
    private String rawLine;
    private String message;

    public ImportError() {}

    public ImportError(Long importId, int lineNo, String rawLine, String message) {
        this.importId = importId;
        this.lineNo = lineNo;
        this.rawLine = rawLine == null ? null : rawLine.length() > 2000 ? rawLine.substring(0, 2000) : rawLine;
        this.message = message.length() > 500 ? message.substring(0, 500) : message;
    }

    public Long getId() { return id; }
    public Long getImportId() { return importId; }
    public int getLineNo() { return lineNo; }
    public String getRawLine() { return rawLine; }
    public String getMessage() { return message; }
}
