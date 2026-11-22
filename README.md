# Automated Manufacturing MIS & Rejection Report Generator (PS-005)

Takes production and quality data exported from the PMS and turns it into standardized management reports:

- **Weekly Foundry report**
- **Weekly Machine Shop report**
- **Monthly Rejection report**

Each report comes as both PDF and Excel. They can be generated on demand or on a schedule, archived, reviewed with remarks, approved, and emailed out.

```
PMS (CSV / Excel export, or DB view via JDBC)
   │  import + validation (bad rows -> error report, duplicates skipped)
   ▼
Reporting model (PostgreSQL / H2)  ──►  Dashboard (React)
   │
   ├──► Report builder ──► Excel (Apache POI) + PDF (OpenPDF) ──► archive
   └──► Scheduler (Mon 09:00 weekly, 2nd 09:00 monthly) ──► email to distribution list
```

## Folder layout

| Path | What |
| --- | --- |
| `backend/` | Spring Boot 3.3 / Java 21 API: import, KPIs, report generation, scheduler, mail |
| `frontend/` | React + TypeScript (Vite) officer UI: dashboard, reports, imports, distribution lists |
| `tools/generate_pms_data.py` | Synthetic PMS data generator with realistic patterns |
| `data/sample/` | Generated sample `production.csv` and `inspection.csv` (6 months) |
| `docker-compose.yml` | Optional PostgreSQL + MailHog |

## Run it (Windows)

Prerequisites: **JDK 21**, **Maven 3.9+** (or IntelliJ IDEA's bundled Maven), **Node 20+**, **Python 3.10+**.

**1. Backend** (uses an embedded H2 file database by default, so there's nothing to install)

```powershell
cd backend
mvn spring-boot:run
```

The API comes up at http://localhost:8080 and Flyway creates the schema and master data. In IntelliJ, open `backend/pom.xml` as a project and run `MisApplication`.

**2. Frontend**

```powershell
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. The dev server proxies `/api` to the backend.

**3. Load data.** Go to **PMS Data Import** and upload `data/sample/production.csv`, then `data/sample/inspection.csv`. The inspection file has about 11.7k rows, so expect it to take a few seconds.

**4. Use it**
- **Dashboard:** period presets, department/part filters, KPI tiles with change vs. the previous period, daily trend, defect Pareto. Click a product row to drill into that part.
- **Reports:** each report card is pre-filled with last week or last month. Click **Generate**, then **Review** to add remarks and approve. Approving rebuilds the PDF with the sign-off.
- **Run weekly job now** triggers the scheduler immediately, so the demo doesn't have to wait for Monday.

To regenerate sample data: `python tools/generate_pms_data.py --days 365`

## PostgreSQL and email (optional)

```powershell
docker compose up -d
cd backend
mvn spring-boot:run "-Dspring-boot.run.profiles=postgres"
```

To test scheduled emails, set `mis.mail.enabled: true` in `backend/src/main/resources/application.yml`, add a recipient under **Distribution**, then click **Run weekly job now**. The mail appears at http://localhost:8025 (MailHog).

## Import file format

Headers are case-insensitive. Dates can be `yyyy-MM-dd`, `dd-MM-yyyy` or `dd/MM/yyyy`. Both `.csv` and `.xlsx` are accepted. Blank templates can be downloaded from the import page.

**Production:** `date, shift (A/B/C), dept_code (FDY/MCS), part_no, machine_code (required for MCS), work_order, planned_qty, produced_qty, poured_weight_kg (foundry)`

**Inspection:** `date, shift, dept_code, part_no, stage, work_order, inspected_qty, accepted_qty, rejected_qty, reworked_qty, defect_code, rejected_weight_kg`. Write one row per defect. `accepted + rejected + reworked` must equal `inspected`. If `rejected_weight_kg` is blank, it is computed from the part's unit weight.

Validation rejects these rows with a reason: unknown department/part/machine/defect, bad shift, negative quantities, quantities that don't add up, future dates, and a defect code from the wrong department. Rejected rows can be downloaded as CSV. Rows that are already loaded are skipped, so re-uploading the same export is safe.

## KPI definitions

| KPI | Formula |
| --- | --- |
| Plan achievement % | produced / planned |
| Rejection % (count) | rejected / inspected |
| Rejection % (weight) | rejected kg / (rejected kg + good kg) |
| Casting yield % (foundry) | good casting kg / metal poured kg |
| Rework % | reworked / inspected |
| PPM | rejected / inspected × 1,000,000 |
| Cost of rejection | rejected qty × part unit cost |

All of these are defined in one place, `backend/.../kpi/KpiModels.java`. **Confirm the formulas with the plant before the demo.**

## Connecting the real PMS

Set the following in `application.yml`:

```yaml
mis:
  pms:
    jdbc:
      enabled: true
      url: jdbc:postgresql://pms-host:5432/pms        # read-only user on a reporting view
      username: mis_reader
      password: ...
      cron: "0 30 6 * * *"
      production-query: >
        select prod_date as date, shift, dept as dept_code, item_code as part_no, mc_code as machine_code, wo_no as work_order,
               plan_qty as planned_qty, prod_qty as produced_qty, pour_wt as poured_weight_kg
        from pms.v_production where prod_date >= ?
      inspection-query: >
        select ... from pms.v_inspection where insp_date >= ?
```

Map the PMS column names to the import names using SQL aliases. The connector reuses the same validation and duplicate checks as file uploads.

## Configuration (`application.yml`)

| Key | Default | Meaning |
| --- | --- | --- |
| `mis.company-name`, `mis.plant-name` | Plant MIS | Header printed on every report |
| `mis.alerts.rejection-threshold-pct` | 5.0 | Rows above this are highlighted red |
| `mis.schedule.weekly-cron` / `monthly-cron` | Mon 09:00 / 2nd 09:00 | Report schedule (IST) |
| `mis.mail.enabled` | false | Email scheduled reports |
| `mis.storage-dir` | ./storage/reports | Where generated files are archived |

## API summary

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/api/imports/{production\|inspection}` | Upload a CSV or XLSX file (multipart `file`) |
| GET | `/api/imports`, `/api/imports/{id}/errors.csv` | Import history, rejected rows |
| GET | `/api/dashboard?from&to&dept&part` | Dashboard data |
| GET | `/api/data/freshness` | Latest loaded dates and missing shifts |
| GET | `/api/reports/types` | Report types with default periods |
| POST | `/api/reports/{type}/generate?from&to&dept&part` | Generate PDF + Excel |
| GET | `/api/reports/runs`, `/api/reports/runs/{id}/download?format=pdf\|excel` | Archive, download |
| PUT | `/api/reports/runs/{id}/sign-off` | `{remarks, approvedBy}` |
| POST | `/api/schedule/run-now?job=weekly\|monthly` | Trigger the scheduler |

## Next steps

- Replace the layouts with the organizers' **approved report formats**. Content is built in `ReportBuilder` and styling lives in `ExcelReportWriter` / `PdfReportWriter`.
- Add charts inside the Excel/PDF files (Pareto, trend). Today the charts appear only on the dashboard.
- Add role-based login (HOD / QA / Management / Admin) with Spring Security.
- Add threshold alert emails, saved filter presets, and a mobile layout.
