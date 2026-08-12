# Schema Proposal — Claim History: Snapshot Viewer, Unique Constraints, Review Workflow

Status: **PROPOSAL ONLY — nothing in this document has been applied to the database.**
Drafted 2026-08-07 per leadership review requirements #1 (upsert/duplication) and #2
(historical snapshot viewer), plus the three follow-up asks (review workflow, trend
chart — already shipped, alert badge). Needs explicit go-ahead before any of this is
migrated onto the real `workshop-mis-dashboard` Postgres database.

No Flyway/Liquibase exists in this app — schema currently grows purely via Hibernate
`ddl-auto=update`. Everything below is written as plain SQL for review purposes; the
actual mechanism (Hibernate auto-DDL vs a one-time manual migration script) is a
separate decision (see Open Questions).

---

## A. Unique constraints (closes out requirement #1)

The two matching-gap fixes shipped 2026-08-07 (JC-Number fallback for blank Claim
Number; per-occurrence disambiguation for blank Part No) close the *application-level*
duplication risk going forward. A DB-level constraint is the backstop that makes it
structurally impossible even if application logic regresses later. **Both constraints
below can only be added AFTER the existing duplicate rows are cleaned up** — Postgres
refuses to create a unique index over data that already violates it, and today
`warranty_claim` is 92.8% duplicate rows and `spare_consumption` is 65.9% duplicate
(among part-numbered rows). That cleanup is a separate, real data mutation and needs
its own explicit go-ahead per our standing rule — **not proposed here**, just flagged
as the hard dependency that blocks this section.

### warranty_claim

```sql
-- Backstops the primary (Claim-Number-based) matching path.
-- NULLs don't collide under a plain UNIQUE constraint in Postgres, so this
-- does nothing for the blank-Claim-Number subset - that's what the partial
-- index below is for.
ALTER TABLE warranty_claim
  ADD CONSTRAINT uq_warranty_claim_number UNIQUE (claim_number);

-- Backstops the JC-Number fallback path added in the 2026-08-07 fix -
-- enforces at most one blank-Claim-Number row per JC Number.
CREATE UNIQUE INDEX uq_warranty_claim_jc_when_no_claim_number
  ON warranty_claim (jc_number)
  WHERE claim_number IS NULL;
```

### spare_consumption

Cannot be a plain unique constraint on `(invoice_number, part_number)` — the
2026-08-07 fix *deliberately* allows multiple rows to share an invoice + blank Part No
(there's no reliable way to tell those genuinely-distinct lines apart, so forcing
uniqueness there would silently start dropping/merging real data again, recreating the
exact bug just fixed). The constraint has to mirror that same distinction: enforce
uniqueness only where Part No is real.

```sql
-- Only scoped to rows with a real (non-blank) Part No - deliberately excludes
-- the ambiguous blank-Part-No subset the app-level fix already treats as
-- "insert fresh, no reliable identity to enforce."
CREATE UNIQUE INDEX uq_spare_consumption_key_when_real_part
  ON spare_consumption (COALESCE(invoice_number, order_number), part_number)
  WHERE part_number IS NOT NULL AND part_number <> '';
```

---

## B. Upload batch + snapshot tables (requirement #2)

### Why not reconstruct from the change log instead of storing full snapshots?

Considered and rejected: today's change log only tracks a curated subset of fields (4
of 14 on Warranty Claim, 9 of 25 on Spare Consumption) — chosen specifically for
discrepancy detection, not as a complete audit trail. Reconstructing "the full row as
it looked" from it is impossible for every untracked column (branch, service advisor,
part description, billing type, all the GST fields, etc.) without first turning the
change log into a full field-by-field audit log for every column — a bigger, separate
change with its own performance implications (spare_consumption's change log is
already 1.6M rows after just 8 uploads tracking only 9 fields; tracking all 25 would
multiply that further). Storing an explicit full snapshot per upload is the more
direct answer to what was actually asked ("the complete dataset exactly as it looked"),
at the cost of extra storage — addressed below.

### New table: `upload_batch`

A first-class, queryable version of what today is only an ephemeral UUID
(`uploadBatchId`) stamped onto change-log rows and never persisted anywhere else. Reuses
that same UUID rather than inventing a second identifier, so change-log rows and
snapshot rows for the same upload stay correlated via one shared value.

```sql
CREATE TABLE upload_batch (
    id                BIGSERIAL PRIMARY KEY,
    entity_type       VARCHAR(50) NOT NULL,   -- 'WARRANTY_CLAIM' | 'SPARE_CONSUMPTION'
    batch_uuid        VARCHAR(36) NOT NULL,   -- the existing uploadBatchId, reused as-is
    uploaded_at       TIMESTAMP NOT NULL,
    original_filename VARCHAR(255),
    row_count         INTEGER,                -- rows captured in this batch's snapshot
    new_count         INTEGER,
    updated_count     INTEGER,
    unchanged_count   INTEGER,
    UNIQUE (entity_type, batch_uuid)
);
CREATE INDEX idx_upload_batch_entity_uploaded_at ON upload_batch (entity_type, uploaded_at DESC);
```

Powers the batch picker ("show me the list of past uploads, by date, for Warranty
Claim / Spare Consumption") without touching the snapshot tables at all.

### New tables: `warranty_claim_snapshot`, `spare_consumption_snapshot`

One full copy of every column the live table has (minus the live table's own `id` —
a snapshot row's identity is `(upload_batch_id, claim_number/jc_number)`, not a PK
that would falsely imply linkage across time), tagged with which batch it belongs to.

```sql
CREATE TABLE warranty_claim_snapshot (
    id                    BIGSERIAL PRIMARY KEY,
    upload_batch_id       BIGINT NOT NULL REFERENCES upload_batch(id),
    jc_number             VARCHAR(255),
    claim_number          VARCHAR(255),
    claim_status          VARCHAR(255),
    claim_amount          DOUBLE PRECISION,
    approved_amount       DOUBLE PRECISION,
    settled_amount        DOUBLE PRECISION,
    vehicle_number        VARCHAR(255),
    branch                VARCHAR(255),
    service_advisor       VARCHAR(255),
    prwo_number           VARCHAR(255),
    claim_date            VARCHAR(255),
    vcm_comment           TEXT,
    claim_settled_by_sale VARCHAR(255),
    claim_type            VARCHAR(255)
);
CREATE INDEX idx_wcs_batch ON warranty_claim_snapshot (upload_batch_id);

CREATE TABLE spare_consumption_snapshot (
    id                       BIGSERIAL PRIMARY KEY,
    upload_batch_id          BIGINT NOT NULL REFERENCES upload_batch(id),
    jc_number                VARCHAR(255),
    invoice_number            VARCHAR(255),
    order_number              VARCHAR(255),
    part_number                VARCHAR(255),
    part_description          TEXT,
    billing_type              VARCHAR(255),
    branch                    VARCHAR(255),
    sold_qty                  DOUBLE PRECISION,
    labour_amount              DOUBLE PRECISION,
    spare_amount               DOUBLE PRECISION,
    total_invoice_amount       DOUBLE PRECISION,
    invoice_date               VARCHAR(255),
    division                   VARCHAR(255),
    invoice_status             VARCHAR(255),
    mode_of_payment            VARCHAR(255),
    invoice_type               VARCHAR(255),
    part_type                  VARCHAR(255),
    tm_part_indicator           VARCHAR(255),
    product_category            VARCHAR(255),
    category                    VARCHAR(255),
    order_type                  VARCHAR(255),
    order_sub_type              VARCHAR(255),
    dealer                      VARCHAR(255),
    rate                        DOUBLE PRECISION,
    tax_amount_after_discount   DOUBLE PRECISION,
    cgst                        DOUBLE PRECISION,
    igst                        DOUBLE PRECISION,
    sgst                        DOUBLE PRECISION,
    utgst                       DOUBLE PRECISION
);
CREATE INDEX idx_scs_batch ON spare_consumption_snapshot (upload_batch_id);
```

### How it gets populated

At the end of each `importWarranty()` / `importSpare()` call, **after** the upsert's
`saveAll()` succeeds, one extra step: save an `upload_batch` row, then copy the
*entire current table* (i.e. `findAll()`, taken right after this upload's changes
landed) into the matching snapshot table tagged with this batch's id. The whole
call (upsert + batch record + snapshot copy) should be wrapped in one `@Transactional`
boundary — right now `importWarranty`/`importSpare` aren't explicitly transactional, so
that's an additional small fix needed alongside this, not just an addition, to avoid a
half-written batch if anything fails partway.

### New read endpoints + UI

- `GET /api/upload-batches?entityType=WARRANTY_CLAIM` — list batches for the picker
  (date, filename, row/new/updated counts).
- `GET /api/warranty-claim-history/snapshot/{batchId}` and the Spare Consumption
  equivalent — full snapshot rows for one batch.
- A third tab alongside today's "🚩 Flagged Discrepancies" / "🗐 Full Change History"
  in the Claim History section — "📷 Snapshot Viewer" or similar: pick a batch from a
  date-sorted dropdown, see the full table exactly as it looked right after that
  upload landed.

### Storage cost, honestly

Every upload duplicates the *entire current table* into its snapshot table. Real
table sizes will shrink substantially once the duplicate cleanup (Section A's
dependency) happens — today's counts are inflated by the very duplication bug being
fixed. Even so, this is a genuine, unbounded-over-time storage trade-off in exchange
for true point-in-time browsing; see Open Questions for retention.

---

## C. Review workflow + alert badge columns (requirement #3 follow-ups)

Small addition, same migration batch as convenient — new columns directly on the
existing change-log tables (not a new table), since a "discrepancy" is really just a
row in `warranty_claim_change_log` / `spare_consumption_change_log` that the
suspicious-transition rule flagged; marking it reviewed is naturally a few columns on
that same row.

```sql
ALTER TABLE warranty_claim_change_log
  ADD COLUMN is_reviewed  BOOLEAN DEFAULT FALSE,
  ADD COLUMN review_note  TEXT,
  ADD COLUMN reviewed_by  VARCHAR(255),   -- free-text name typed in - no login system exists (user's own call, 2026-08-07)
  ADD COLUMN reviewed_at  TIMESTAMP;

ALTER TABLE spare_consumption_change_log
  ADD COLUMN is_reviewed  BOOLEAN DEFAULT FALSE,
  ADD COLUMN review_note  TEXT,
  ADD COLUMN reviewed_by  VARCHAR(255),
  ADD COLUMN reviewed_at  TIMESTAMP;
```

The alert badge (red dot/count near "Claim History" in the sidebar) then just becomes
`COUNT(*) WHERE is_reviewed = false` over the existing flagged-discrepancy query — no
extra schema needed beyond these four columns.

---

## Suggested sequencing

1. **Data remediation** (dedup existing rows) — separate step, needs its own
   preview + go-ahead (real DELETE/UPDATE statements on real data).
2. **Section A** (unique constraints) — only possible after step 1.
3. **Section B** (upload_batch + snapshot tables) — independent of steps 1–2, can go
   any time; only needs the small `@Transactional` fix alongside it.
4. **Section C** (review columns) — fully independent, smallest/lowest-risk change
   here, could go first if you want a quick win.

## Decisions (2026-08-07)

1. **Snapshot retention**: keep forever, no pruning for now. Storage is cheap at this
   scale; a retention/prune job can be added later without any redesign if it ever
   becomes a real problem.
2. **Scope**: built only for Warranty Claim + Spare Consumption, as asked.
   `upload_batch.entity_type` stays generic so other entities can opt in later without
   a redesign, but their snapshot tables aren't being built now.

## Still open

- **Snapshot write timing** — synchronous inside the upload request (simplest to
  build; adds latency roughly proportional to table size) vs. a deferred background
  job. Given today's table sizes (tens of thousands of rows, shrinking further after
  dedup) I'd default to synchronous unless uploads are already slow — will build it
  synchronous unless told otherwise.
- **Migration mechanism** — Hibernate `ddl-auto=update` will auto-create the new
  `*_snapshot`/`upload_batch` tables and the new change-log columns on next app
  startup once the entities exist in code (same as every other table in this app).
  The unique constraints/partial indexes in Section A and the data dedup do NOT come
  from Hibernate auto-DDL though — those need a manual one-time SQL script run by
  hand, and only after the dedup step.
