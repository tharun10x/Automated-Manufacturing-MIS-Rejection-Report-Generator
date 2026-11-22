package com.sakthi.mis.api;

import com.sakthi.mis.domain.ImportError;
import com.sakthi.mis.domain.ImportLog;
import com.sakthi.mis.ingest.ImportService;
import com.sakthi.mis.ingest.SourceRow;
import com.sakthi.mis.ingest.TabularReader;
import com.sakthi.mis.repo.ImportErrorRepository;
import com.sakthi.mis.repo.ImportLogRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/imports")
public class ImportController {

    private final ImportService importService;
    private final ImportLogRepository logRepo;
    private final ImportErrorRepository errorRepo;

    public ImportController(ImportService importService, ImportLogRepository logRepo, ImportErrorRepository errorRepo) {
        this.importService = importService;
        this.logRepo = logRepo;
        this.errorRepo = errorRepo;
    }

    /** Upload a PMS export. type = production | inspection. Accepts .csv and .xlsx. */
    @PostMapping(value = "/{type}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportLog upload(@PathVariable String type, @RequestParam("file") MultipartFile file) throws IOException {
        List<SourceRow> rows = TabularReader.read(file.getOriginalFilename(), file.getInputStream());
        return switch (type.toLowerCase()) {
            case "production" -> importService.importProduction(file.getOriginalFilename(), "UPLOAD", rows);
            case "inspection" -> importService.importInspection(file.getOriginalFilename(), "UPLOAD", rows);
            default -> throw new IllegalArgumentException("type must be 'production' or 'inspection'");
        };
    }

    @GetMapping
    public List<ImportLog> history() {
        return logRepo.findTop50ByOrderByStartedAtDesc();
    }

    @GetMapping("/{id}/errors")
    public List<ImportError> errors(@PathVariable Long id) {
        return errorRepo.findByImportIdOrderByLineNo(id);
    }

    /** Rejected rows as CSV so the officer can fix them in PMS / Excel and re-upload. */
    @GetMapping("/{id}/errors.csv")
    public ResponseEntity<byte[]> errorsCsv(@PathVariable Long id) {
        StringBuilder sb = new StringBuilder("line,error,original_row\n");
        for (ImportError e : errorRepo.findByImportIdOrderByLineNo(id)) {
            sb.append(e.getLineNo()).append(',').append(csv(e.getMessage())).append(',').append(csv(e.getRawLine())).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=import-" + id + "-errors.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Empty template with the expected headers. */
    @GetMapping("/template/{type}.csv")
    public ResponseEntity<byte[]> template(@PathVariable String type) {
        List<String> cols = "inspection".equalsIgnoreCase(type) ? ImportService.INSPECTION_COLUMNS : ImportService.PRODUCTION_COLUMNS;
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + type + "-template.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body((String.join(",", cols) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static String csv(String s) {
        if (s == null) return "";
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
