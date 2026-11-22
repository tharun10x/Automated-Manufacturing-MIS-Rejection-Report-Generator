# CLAUDE.md

Project: PS-005 Automated Manufacturing MIS & Rejection Report Generator (hackathon prototype).
The problem: turn PMS production/quality data into weekly Foundry, weekly Machine Shop and monthly Rejection reports, automatically.

## Layout
- `backend/`: Spring Boot 3.3, Java 21, Maven, package `com.sakthi.mis`
  - `ingest/`: CSV/XLSX/JDBC import, validation, duplicate skipping (`ImportService` is the single entry point)
  - `kpi/`: `KpiQueries` (JPQL only; must stay portable across H2 and PostgreSQL), `KpiModels` (the one place KPI formulas live)
  - `report/`: `ReportBuilder` (content + rule-based summary) -> `ReportDocument` -> `ExcelReportWriter` / `PdfReportWriter`
  - `schedule/`: cron jobs + email; `api/`: REST controllers
  - DB schema only via Flyway in `src/main/resources/db/migration` (never `ddl-auto=update`)
- `frontend/`: React + TypeScript + Vite, ECharts. `src/api.ts` mirrors backend JSON shapes; keep them in sync.
- `tools/generate_pms_data.py`: synthetic data; master codes must match `V2__master_data.sql`.

## Commands
- Backend: `cd backend && mvn spring-boot:run` (H2) | `mvn test` | `-Dspring-boot.run.profiles=postgres`
- Frontend: `cd frontend && npm install && npm run dev` | `npm run build` (type-checks)
- Data: `python tools/generate_pms_data.py`

## Conventions
- New report = new case in `ReportType` + a method in `ReportBuilder`; writers are generic and should not need changes.
- Table cells in `ReportDocument.Section`: `Double` = percent, `BigDecimal` = amount/weight, `Long` = count, `LocalDate` = date.
- PDFs use built-in Helvetica: no rupee symbol, use "Rs".
- Constructor injection, records for DTOs, no Lombok.
