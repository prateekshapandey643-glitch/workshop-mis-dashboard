# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A Spring Boot backend that ingests Excel/CSV/TSV exports from a dealership's SAP-style
workshop/parts-sales portal (Job Cards, Job Card Invoices, Warranty Claims, Spare
Consumption, Invoice Cancellations, OTC Sales, Offtake/stock movement, Service Advisors),
stores them in Postgres, and serves a single-page vanilla-JS dashboard + ad-hoc "Report
Builder" over REST APIs. There is no separate frontend project — the entire UI is
`src/main/resources/static/index.html` (~5,700 lines of inline JS/CSS), served as a static
resource by Spring Boot itself.

**`README.md` is stale** — it describes an earlier 5-entity/MySQL version of this project.
The actual code has grown to 9 entities and runs on PostgreSQL (see `application.properties`).
Don't trust the README's data-linking table or entity list; trust the code.

## Build, run, test

```bash
./mvnw clean install        # build (mvnw.cmd on native Windows shells)
./mvnw spring-boot:run       # run on http://localhost:8081
./mvnw test                  # run all tests
./mvnw test -Dtest=WorkshopMisDashboardApplicationTests   # run a single test class
```

There is currently only one test (`WorkshopMisDashboardApplicationTests`, a context-load
smoke test) — no service/controller unit tests exist yet.

Requires a running PostgreSQL instance matching `src/main/resources/application.properties`
(`workshop-mis-dashboard` db on `localhost:5432`, user `postgres`). Hibernate
`ddl-auto=update` creates/alters tables automatically on startup — there are no migration
scripts (no Flyway/Liquibase).

## Architecture

Package root: `com.invenlogic.workshopmis`. Standard layered structure — every entity
generally has an `entity/`, `repository/`, one or two `controller/`s, and (for
upload-capable entities) a `service/*ExcelService` — but the layers aren't symmetric, so
don't assume one exists just because another does; check first.

### The upload → import-service → entity pipeline

Each Excel-sourced entity has:
- an **`*UploadController`** (e.g. `JobCardUploadController`) exposing
  `POST /api/upload/<name>`, accepting `multipart/form-data` with key `file`, delegating
  straight to its `*ExcelService`
- an **`*ExcelService`** (e.g. `JobCardExcelService`, `WarrantyExcelService`) that does the
  actual parsing and upserting

Import services (see `JobCardExcelService` as the canonical example) all follow the same
pattern:
1. Read the header row and build a **header-name → column-index map** (case-insensitive,
   trimmed) instead of relying on fixed column positions — source exports reorder/add
   columns over time.
2. Parse rows into entities **keyed by natural key** (JC Number / Order Number / Invoice
   Number) in a `LinkedHashMap`, so a duplicate key later in the same file overwrites the
   earlier one.
3. Look up existing DB rows by that same key, **batched via `TsvUtils.chunk(..., 5000)`** —
   a single unbatched `WHERE key IN (...)` over a large file can exceed Postgres/JDBC's
   ~65,535 bind-parameter limit.
4. **Diff field-by-field** against the existing row; only touch rows that actually changed
   (tracked as new / updated / unchanged counts, plus explicit status-change tracking for
   Job Cards) rather than blindly overwriting on every re-upload.
5. Return a `Map<String, Object>` summary (counts + skipped-row reasons) — there's no
   dedicated DTO for import results.

`OtcSaleImportService` and `OfftakeImportService` differ slightly: their source files are
tab-delimited, UTF-16-encoded exports (not real `.xlsx`), so they go through
`TsvUtils.detectCharset` / `detectDelimiter` / `splitLine` instead of Apache POI.

### Branch derivation — a recurring gotcha

JC Numbers and Order Numbers encode the branch as their **3rd hyphen-separated segment**:
`JC-ShrBsr-IP1-2425-000001` → branch code `IP1`. The 2nd segment (`ShrBsr`) is a *constant
dealer code shared by every branch*, not the branch — an earlier version of this code read
`parts[1]` instead of `parts[2]` and got this wrong everywhere. `TsvUtils.deriveBranchFromKey`
/ `resolveLocation` are now the one shared implementation (codes `IP1`/`BP2`/`EP1`/`AA1` →
`Indore`/`Bhopal`/`Ujjain`/`Ashta`); each import service also keeps its own private
`deriveBranch()` copy of the same logic. `AdminController.GET /api/admin/backfill-branches`
is a one-time, idempotent maintenance endpoint that re-derives `branch` for any legacy row
still stuck with a null/blank branch *or* a raw untranslated code (`TsvUtils.isBadBranchValue`)
from before the fix. When adding a new branch/dealer code, update `BRANCH_CODE_NAMES` and
`BAD_BRANCH_VALUES` in `TsvUtils` together.

### Report Builder entity controllers

Separate from the upload flow, most entities also get a **read/write REST controller**
(`JobCardController`, `OtcController`, `OfftakeController`, `ServiceAdvisorController`,
`SpareConsumptionController`, `WarrantyClaimController`, `InvoiceCancelController`,
`JobCardInvoiceController`) so the frontend's "Report Builder" screen can treat each as a
generic data source. The recurring shape, when present:
- `GET /search?q=&branch=&status=&page=&size=` — free-text + filter search via a repository
  `@Query` (see `JobCardRepository.search`), paged with `PageRequest`
- `GET /distinct-values?field=` — powers the Custom AutoFilter "pick a value" dropdown via
  `DistinctValueUtil.distinctStrings`, a generic Criteria-API `SELECT DISTINCT`. **`field` is
  always checked against a per-controller `DISTINCT_VALUE_FIELDS` whitelist before use** —
  it is never safe to pass an unvalidated field name into `root.get(...)`, so if you add a
  new filterable field, add it to that controller's whitelist rather than removing the check.
- `GET /status-options` — cheap dedicated `DISTINCT status` query, separate from
  `distinct-values`, so the UI's status pills don't need to fetch/parse full rows
- `POST` / `PUT /{id}` / `DELETE /{id}` — manual CRUD for records added directly through the
  UI rather than via Excel upload (only on some controllers — e.g. `ServiceAdvisorController`
  and `OtcController` have it, `JobCardController` and `InvoiceCancelController` don't)

### Cross-table linking (`MISReportService`)

`GET /api/mis/{jcNumber}` combines **JobCard + SpareConsumption + InvoiceCancel** into one
`MISReportDTO`, matched by JC Number (case-insensitive). Note this does *not* match the
README's description (which also mentions Service Advisor and a 5-table join) — the current
`MISReportService` only touches those three repositories. Throws
`JcNumberNotFoundException` (→ `404` via `GlobalExceptionHandler`) if the Job Card itself
isn't found; missing spare/invoice-cancel data is just left null on the DTO.

### Dashboards vs. reports

- **`DashboardController`** (`/api/dashboard/*`) — one method per KPI tile/dashboard,
  aggregation queries against repositories (mostly `SUM`/`COUNT` `@Query`s), plus
  drill-down list endpoints (e.g. `/open-jobcards`, `/spare-consumption-pending`) that back
  click-through-to-detail on the frontend. "Pending" amounts throughout mean *not yet Paid*
  (billing type ≠ `Paid`), not calculated from due dates.
- **`SalesReportService`** (`/api/sales-report`) — a separate monthly/yearly revenue
  rollup combining JobCardInvoice + OtcSale + SpareConsumption, with each source
  independently toggleable via query params (the frontend's Settings panel flips these and
  re-fetches). Dates on OtcSale/SpareConsumption are free-text and parsed with
  `TsvUtils.parseFlexibleDate` (tries several `dd/MM/yyyy`-style formats); unparseable dates
  are counted and excluded rather than crashing the report.
- **`ExcelExportService`** / `ExportController` (`/api/export/*`) — the inverse of the
  import services: dumps a repository's full contents back out to `.xlsx` via POI.

### Error handling

`GlobalExceptionHandler` is a single `@ControllerAdvice` for the whole app: generic
`Exception` → 500, `MultipartException` → 400 (bad/oversized upload),
`JcNumberNotFoundException` → 404. There's no per-controller exception handling beyond this.

### Status text normalization

Source exports use inconsistent status strings — e.g. Job Card status arrives as `"Cancel"`
but the rest of the app (dashboard tiles, filters) standardizes on `"Cancelled"`. This kind
of normalization happens inline in the relevant `*ExcelService` at import time (see
`JobCardExcelService.normalizeStatus`), not at query time — so a raw DB read (or a `psql`
query) may still show the old text for rows imported before a normalization rule was added.

## Configuration notes

- `spring.servlet.multipart.max-file-size`/`max-request-size` are raised to 50MB in
  `application.properties` — the Spring default (1MB file / 10MB request) silently reset
  the connection mid-transfer on real workshop Excel exports.
- `management.endpoints.web.exposure.include=*` exposes all Actuator endpoints
  unauthenticated — fine for local dev, worth tightening before any real deployment.
- Lombok is a declared dependency but not actually used in the entities checked so far
  (they're hand-written getters/setters) — don't assume `@Data`/`@Getter` will apply unless
  you see it on the specific class.
