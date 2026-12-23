# Automated Manufacturing MIS & Rejection Report Generator (PS-005)

Takes production and quality data exported from the PMS and turns it into standardized management reports:

- **Weekly Foundry report**
- **Weekly Machine Shop report**
- **Monthly Rejection report**

Each report comes as both PDF and Excel. They can be generated on demand or on a schedule, archived, reviewed with remarks, approved, and emailed out.

Access is behind a sign-in page with four roles (Viewer, Officer, Approver, Admin); see [Sign-in and roles](#sign-in-and-roles). Sign-in with the company's Active Directory is built in (off by default) and is switched on with a setting once IT provides the server details; see [Switching sign-in to Active Directory / LDAP](#switching-sign-in-to-active-directory--ldap).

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
| `frontend/` | React + TypeScript (Vite) UI: sign-in, dashboard, reports, imports, distribution lists, users |
| `backend/.../security/` | Spring Security config, login/logout API, roles, initial users, login throttle |
| `tools/generate_pms_data.py` | Synthetic PMS data generator with realistic patterns |
| `data/sample/` | Generated sample `production.csv` and `inspection.csv` (6 months) |
| `docker-compose.yml` | Optional PostgreSQL + MailHog |
| `frontend/public/` | Sakthi Auto logos: `sakthi-logo.png` (login page) and `sakthi-trident.png` (top bar) |

## Run it (Windows)

Prerequisites: **JDK 21**, **Maven 3.9+** (or IntelliJ IDEA's bundled Maven), **Node 20+**, **Python 3.10+**.

**1. Backend** (uses an embedded H2 file database by default, so there's nothing to install)

```powershell
cd backend
mvn spring-boot:run
```

The API comes up at http://localhost:8080 and Flyway creates the schema, master data and the users table. On the first start it also creates four users and prints their passwords once in the log (see [Sign-in and roles](#sign-in-and-roles); set `MIS_SECURITY_INITIAL_PASSWORD` first if you want to choose the password). In IntelliJ, open `backend/pom.xml` as a project and run `MisApplication`.

**2. Frontend**

```powershell
cd frontend
npm install
npm run dev
```

Open http://localhost:5173 (or http://127.0.0.1:5173) and sign in (for example as `admin`). The dev server proxies `/api` to the backend.

To demo from another device on the same network (a phone or a judge's laptop), start the frontend with
`npm run dev -- --host` and add that address to the allowed list before starting the backend, otherwise sign-in
there is refused (403):

```powershell
$env:MIS_CORS_ORIGINS = "http://localhost:5173,http://127.0.0.1:5173,http://192.168.1.20:5173"   # your PC's LAN IP
```

**3. Load data.** Signed in as `officer` or `admin`, go to **PMS Data Import** and upload `data/sample/production.csv`, then `data/sample/inspection.csv`. The inspection file has about 11.7k rows, so expect it to take a few seconds.

**4. Use it**
- **Dashboard:** period presets, department/part filters, KPI tiles with change vs. the previous period, daily trend, defect Pareto. Click a product row to drill into that part.
- **Reports:** each report card is pre-filled with last week or last month. An officer clicks **Generate**; an approver opens **Review** to add remarks and approve. Approving signs the report with the approver's name and rebuilds the PDF with the sign-off.
- **Run weekly job now** (admin only) triggers the scheduler immediately, so the demo doesn't have to wait for Monday.
- **Users** (admin only): add users, change roles, disable accounts, reset passwords.

To regenerate sample data: `python tools/generate_pms_data.py --days 365`

## Sign-in and roles

Every `/api/**` call requires a signed-in user (Spring Security, server-side session + CSRF token).

| Role | Can |
| --- | --- |
| Viewer | Dashboard, report previews, report archive and downloads, import history |
| Officer | Viewer + upload PMS files, generate reports |
| Approver | Officer + add remarks and approve DRAFT reports (signed as the logged-in user) |
| Admin | Everything + distribution lists, "run job now", user management (Users tab) |

On first start (empty `app_user` table) the backend creates `admin`, `approver`, `officer` and `viewer`.
Their password is `MIS_SECURITY_INITIAL_PASSWORD` if you set it before starting; otherwise each gets a random
password that is printed **once** in the startup log (look for "Created initial MIS users"). Change them after signing in
with **Change password** in the top bar (current password, then the new one twice; at least 8 characters). Admins can
also reset anyone's password from the **Users** tab. In Active Directory mode, AD users change their password in AD as usual.

```powershell
$env:MIS_SECURITY_INITIAL_PASSWORD = "choose-a-strong-one"
mvn spring-boot:run
```

Approved reports are final, and approval is refused if the PMS data for that period changed after the draft was
generated (regenerate and review first). The H2 web console is only available with the `dev` profile, for admins.

## Switching sign-in to Active Directory / LDAP

The app has two sign-in modes, chosen with one setting:

| `mis.security.mode` (env `MIS_SECURITY_MODE`) | Who checks the password |
| --- | --- |
| `local` **(default)** | MIS itself, against the passwords stored in the MIS database |
| `ad` | The company Active Directory: staff sign in with their normal Windows username and password |

> **Status:** the `ad` mode is built into the app. We don't have Sakthi Auto's AD server details yet (domain name,
> domain controller address, certificate), so the app runs in `local` mode. Once the company's IT team shares them,
> signing in with company accounts is a configuration change, with no code change needed.

**How `ad` mode works**

- AD checks the password. MIS still decides **who may use MIS and with which role**: the admin adds each person in the
  **Users** tab with their Windows username (for example `rkumar`) and a role. No password is entered for them;
  someone in AD but not in the Users tab cannot sign in.
- Accounts listed in `mis.security.local-accounts` (default: `admin`) keep their MIS password and never go to AD.
  This is backup access, so an admin can still sign in if AD is down.
- On a fresh database only `admin` is created; the demo `approver`, `officer` and `viewer` accounts are skipped.
- MIS cannot change or reset the password of an AD user; that is done in AD as usual.
- Unchanged: the role checks, the 5-attempt lock, the 8-hour session, and the approver name printed on reports.
- The login page shows "Use your company Windows username and password" in this mode.

**Turning it on, once IT provides the details**

```powershell
$env:MIS_SECURITY_MODE = "ad"
$env:MIS_AD_DOMAIN     = "corp.example.com"                    # the AD domain
$env:MIS_AD_URL        = "ldaps://dc01.corp.example.com:636"   # domain controller (LDAPS = encrypted)
# optional:
$env:MIS_AD_ROOT_DN    = "DC=corp,DC=example,DC=com"           # where to look up users, if IT says so
$env:MIS_SECURITY_LOCAL_ACCOUNTS = "admin"                     # comma-separated backup local accounts
mvn spring-boot:run
```

If `ad` mode is set without the domain or URL, the backend refuses to start and names the missing setting. If the
domain controller's certificate is from the company's own certificate authority, import that CA certificate into
the Java trust store first, or LDAPS connections will fail.

**What to ask the company IT team:** the AD domain name, the domain controller address (LDAPS, port 636), the
username format staff type (`rkumar` or `rkumar@corp.example.com`), and the CA certificate if needed.

**Possible later step: roles from AD groups.** Roles could also come from AD groups (for example `MIS-Approvers`) instead of the
Users tab, so IT manages access. That needs those groups created in AD first, plus a small change in
`SecurityConfig.authenticationManager`.

**Tested so far:** `AdModeTest` runs `ad` mode against a closed local port (no real AD). It checks the backup admin
login, that AD users need no MIS password and can't have one set, and that an unreachable AD gives "invalid username or
password". A real AD sign-in can only be tested against the company's AD, ideally a test domain controller first.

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
| `mis.cors-origins` (env `MIS_CORS_ORIGINS`) | http://localhost:5173, http://127.0.0.1:5173 | Addresses the UI may be opened from. Add the PC's LAN address (e.g. `http://192.168.1.20:5173`) to demo from another device, otherwise sign-in there gets 403 |
| `mis.security.initial-password` (env `MIS_SECURITY_INITIAL_PASSWORD`) | empty (random per user) | Password for the four users created on first start |
| `mis.security.mode` (env `MIS_SECURITY_MODE`) | local | `local` or `ad`; see [Active Directory](#switching-sign-in-to-active-directory--ldap) |
| `mis.security.ad-domain`, `ad-url`, `ad-root-dn`, `local-accounts` | empty, empty, empty, admin | Active Directory settings, used only in `ad` mode |
| `server.servlet.session.timeout` | 8h | Idle time before a user must sign in again |
| Profile `dev` | off | Enables the H2 web console (admin only) and H2 `AUTO_SERVER` |

## API summary

All endpoints need a signed-in session except login and `/actuator/health`. Requests other than GET must send the
`X-XSRF-TOKEN` header with the value of the `XSRF-TOKEN` cookie (the frontend does this). Roles include the ones below them.

| Method | Path | Role | Purpose |
| --- | --- | --- | --- |
| POST | `/api/auth/login` | anyone | `{username, password}`; starts a session. 5 wrong passwords lock the username for 5 minutes |
| POST | `/api/auth/logout` | signed in | End the session |
| GET | `/api/auth/me` | signed in | Current user and role |
| GET | `/api/auth/mode` | anyone | `{mode}`: `local` or `ad`, so the login page knows which password to ask for |
| POST | `/api/auth/password` | signed in | Change your own password `{currentPassword, newPassword}`; new must differ and be 8-72 characters |
| GET | `/api/imports`, `/api/imports/{id}/errors.csv` | Viewer | Import history, rejected rows |
| POST | `/api/imports/{production\|inspection}` | Officer | Upload a CSV or XLSX file (multipart `file`) |
| GET | `/api/dashboard?from&to&dept&part` | Viewer | Dashboard data |
| GET | `/api/data/freshness` | Viewer | Latest loaded dates and missing shifts |
| GET | `/api/reports/types` | Viewer | Report types with default periods |
| POST | `/api/reports/{type}/generate?from&to&dept&part` | Officer | Generate PDF + Excel (generated by = signed-in user) |
| GET | `/api/reports/runs`, `/api/reports/runs/{id}/download?format=pdf\|excel` | Viewer | Archive, download |
| PUT | `/api/reports/runs/{id}/sign-off` | Approver | `{remarks, approve}`; DRAFT reports only, approved by = signed-in user |
| GET/POST/DELETE | `/api/schedule/recipients`, `/api/schedule/recipients/{id}` | Admin | Distribution lists |
| POST | `/api/schedule/run-now?job=weekly\|monthly` | Admin | Trigger the scheduler |
| GET/POST | `/api/users` | Admin | List or create users `{username, displayName, role, password}` |
| PUT | `/api/users/{id}` | Admin | `{displayName, role, active}`; you can't change your own role or disable the last admin |
| POST | `/api/users/{id}/password` | Admin | Reset a user's password `{password}` |

Periods (`from`/`to`) can be at most 366 days. Errors: 400 invalid input (for example a period longer than a year), 401 not signed in, 403 role not allowed (or missing CSRF token), 409 report already approved or its data
changed since the draft, 429 login locked.

## Recent changes

**Security**
- Added Spring Security with session login, CSRF protection, role checks on every endpoint and BCrypt password hashes (`V3__users.sql`).
- Five wrong passwords lock that username for 5 minutes.
- The report's "generated by" and "approved by" come from the session; the browser can no longer set them.
- Sign-off only works on DRAFT reports and is refused if the period's PMS data changed after the draft was generated
  (content hash stored in `V4__report_content_hash.sql`). Drafts created before this change must be regenerated before approval.
- `dept` / `part` values are sanitised before they become file names, and every report file must resolve inside `mis.storage-dir` (fixes a path traversal).
- H2 console and `AUTO_SERVER` moved to the `dev` profile.
- Added the `local` / `ad` sign-in switch (`mis.security.mode`, default `local`) for the company Active Directory.
- Sign-in works from both `localhost` and `127.0.0.1`; more addresses can be allowed with `MIS_CORS_ORIGINS`.
- Dashboard, report preview and report generation accept a period of at most one year (366 days); longer ranges get a 400 with a clear message, so one request cannot overload the server.

**Screens**
- Split-screen login page with the Sakthi Auto logo, company summary, key figures and product lines.
- Top bar shows the Sakthi Auto logo (transparent trident with "SAKTHI AUTO"), the signed-in user's name and role,
  **Change password** and **Sign out**. On phones this row sits in one line under the tabs.
- Tabs and buttons follow the user's role; admins get a **Users** tab to add users, change roles, disable accounts and reset passwords.
- **Change password** dialog: current password, new password twice, checked while typing and again on the server.

**Tests:** `SecurityTest` (role matrix, CSRF, logout, sign-off rules, password change, allowed origins, one-year period
limit, path-traversal regression), `AdModeTest` (Active Directory mode without a real server) and `EndToEndTest`. Run them with `mvn test`.

## Next steps

**Before the demo**
- Regenerate the demo reports once (as `officer`) and approve them (as `approver`): drafts made before the sign-off
  rules changed cannot be approved.
- Change the initial passwords, or set `MIS_SECURITY_INITIAL_PASSWORD` on a fresh database.

**Security hardening (from the security audit)**
- Limit the size of uploaded `.xlsx` files; today a whole workbook is loaded into memory.
- Bind PostgreSQL and MailHog in `docker-compose.yml` to `127.0.0.1` so they are not reachable from the network.
- Set `server.servlet.session.cookie.secure: true` once the app is served over HTTPS.

**Features**
- Add charts inside the Excel/PDF files (Pareto, trend). Today the charts appear only on the dashboard.
- Email an alert when rejection goes above `mis.alerts.rejection-threshold-pct`.
- Replace the layouts with the organizers' **approved report formats**. Content is built in `ReportBuilder` and styling lives in `ExcelReportWriter` / `PdfReportWriter`.
- Saved filter presets on the dashboard.

**With Sakthi Auto IT**
- Get the AD details, set `MIS_SECURITY_MODE=ad` and test against their domain controller (see [Switching sign-in to Active Directory / LDAP](#switching-sign-in-to-active-directory--ldap)).
- Use the official logo as SVG (or a white version) in the top bar instead of the text wordmark.

**Polish**
- Load the chart library only when the dashboard opens (the frontend bundle is about 1.4 MB today).
- Fix the remaining lint warnings in `DashboardPage.tsx`.
