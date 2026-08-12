# Workshop MIS Dashboard — Systematic Audit Findings

**Date:** 2026-08-06
**Scope:** Revenue Summary, Spare Consumption, Job Card Invoices, OTC Sales, Offtake, Pending Amounts, Job Card Summary, Drill Down Job Cards, Sales Report, Advisor Performance, Branch Performance, Invoice Cancellation, AMC Analysis, Export Reports.
**Method:** Every finding below was verified against the live app (`http://localhost:8081`) and the real production Postgres database (`workshop-mis-dashboard`) via independent SQL/curl checks — not copied from the app's own queries. Nothing has been fixed yet; this is a findings list only.
**Pattern hunted:** places where the code assumes something about the data or user flow that doesn't hold true in production — hardcoded dropdown/list vs. real distinct values, silent failure modes (filters/exports that fail quietly instead of erroring), and summary numbers that don't match a manual recomputation.

**Totals:** 17 Critical · 10 High · 7 Medium · 16 Low = **50 findings**, plus a Confirmed Clean list at the end.

---

## Critical (17)

Real financial totals or silently corrupted/lost data during ordinary use, with no error surfaced.

1. **[Invoice Cancellation]** All 5,472 real production rows are already corrupted — `jc_number`/`invoice_number`/`cancel_reason`/`cancelled_by` are empty and `branch`/`service_advisor`/all 3 amount fields are NULL on every row. Root cause: the importer reads columns by fixed position, not header name, and the positions are swapped relative to what the app's own export writes.
2. **[Invoice Cancellation]** The import path has no upsert/dedup logic at all — every upload (not just a reimported export) inserts a fresh batch of rows on top of whatever already exists, duplicating the table.
3. **[Invoice Cancellation]** Direct consequence of #1: the "Cancelled Amount" KPI shows ₹0, and the Reason-wise/Branch-wise/Advisor-wise breakdown tables render as a single blank/null row.
4. **[Pending Amounts]** Warranty and AMC "pending" tiles show multi-crore *negative* totals (−₹14,31,04,120.73 / −₹5,73,56,655.30) from a blunt `SUM(claim_amount) − SUM(settled_amount)` across all rows; the app's own "not fully settled" logic says the real outstanding balance is ~₹400 across the whole table.
5. **[Revenue Summary]** The "Labour" KPI card is permanently $0 — it sums `spare_consumption.labour_amount`, hardcoded to 0 at import time for all 140,278 rows, while the real ~₹103.5M in labour revenue sits in `job_card_invoice` and is never queried here.
6. **[OTC Sales]** 100% of rows have `order_value`, `total_parts_amount`, and `parts_tax_amount` = 0 — every OTC financial KPI on the dashboard currently shows zero.
7. **[Offtake]** 100% of rows have `total_invoice_amount`/`total_tax_amount` = 0, **and** `invoice_date`/`po_date` are blank on every row.
8. **[Job Card Invoices]** The "Spares" KPI chip is permanently $0 — `spare_amount` is 0 across all 26,383 rows despite the money clearly being embedded in `total_invoiced_amount`.
9. **[Job Card Invoices]** The default table view is hardcoded to `size=1000` with no pagination UI — the on-screen footer total is 82% short (₹16.2M shown vs. real ₹90.5M) while the KPI chip directly above shows the correct number on the same screen.
10. **[Job Card Summary]** The Date filter 500s on every request that includes it (a JDBC parameter-type error), and the frontend has no `r.ok` check — it silently renders all four KPI tiles as `0` instead of surfacing any error.
11. **[Spare Consumption]** 40.6% of rows (56,926) have `branch = NULL` and vanish from every location filter, including "Select All" (`NULL IN (...)` never matches in SQL).
12. **[Spare Consumption]** The section's footer total is computed from only the first 5,000 of 140,278 rows — ~4.9% of the true total is shown, with no indication anything was truncated.
13. **[Spare Consumption / Export Reports]** Reimporting this entity's own export silently inserts duplicate, zero-valued rows instead of updating existing ones — the export omits Part Number entirely, which is half the upsert key.
14. **[Job Card Invoices / Export Reports]** Reimporting this entity's own export nulls JC Number/Vehicle Number/Branch and zeroes Spare Amount on real, matched existing rows — actively overwritten, not merely skipped.
15. **[Export Reports]** Reimporting the Job Card export imports **zero rows** (its key header, "JC Number", doesn't match what the importer looks for, "jc #", plus 3 more column mismatches).
16. **[Export Reports / OTC Sales]** OTC Sale's export/import round-trip fails entirely: the export is a real `.xlsx`, but the importer unconditionally decodes uploads as UTF-16 tab-delimited text — a format-level mismatch, before header names even come into play.
17. **[Export Reports / Offtake]** Offtake's export/import round-trip fails entirely: same UTF-16-vs-xlsx format mismatch as OTC, plus 7 of 20 header names wrong, including both natural-key columns.

## High (10)

A filter/dropdown/export silently excludes or misrepresents real data, but nothing is corrupted at rest.

18. ✅ **FIXED** (live-fetched status pills + arithmetic "Other" tile, same pattern as the Location fix) ~~[Job Card Summary / Drill Down Job Cards] Hardcoded status pills/tiles (`Open`/`Closed`/`Cancelled`) miss the real "Completed" status — that 1 job card is invisible from every status filter/tile in both sections, though it's still counted in the unfiltered Total.~~
19. ✅ **FIXED** (live-fetched checkbox list, same pattern as Location/Status — unmapped real values now land in a new "Other" group instead of being dropped) ~~[Job Card Invoices] The Billing Type filter's checkbox menu is missing two real `claim_type` values, one carrying real money: "Credit Note" (11 rows, $1,413,302.37) and "TMCV JC Approval Request Claim" (19 rows) — selecting all billing groups still silently undercounts.~~
20. ✅ **FIXED** (live-fetched checkboxes + switched substring-keyword matching to exact-value matching, same pattern as #19) ~~[Spare Consumption] The two most common real `billing_type` values — "Paid" (44% of all rows) and "TMCVAMC" (4.2%) — don't match any keyword in any hardcoded billing-type list in the app and are miscategorized as "Other"/unreachable everywhere.~~
21. ✅ **FIXED** (new AMC-or-FMS "Either" repository queries, scoped to AMC Analysis's own endpoints) ~~[AMC Analysis] The AMC keyword definition used in queries (`%AMC%` only) is stale versus the rest of the app (which also matches `%FMS%`), silently excluding 21 real job cards and 32 associated warranty claims worth ₹4,43,340.~~
22. ✅ **FIXED** (honest framing: captions marking AMC/Labour/Spare as subsets/components, plus a new correctly-computed "Total Outstanding" = Warranty + Invoice tile) ~~[Pending Amounts] The 5 tiles (Warranty/AMC/Invoice/Labour/Spare) aren't mutually exclusive despite the section framing them as additive parts of one outstanding total — AMC is a subset of the rows already summed into Warranty, and Invoice ≈ Labour + Spare.~~
23. ✅ **FIXED** (dateField repointed to `challanDate`, the only 100%-populated Offtake date column, plus a DD/MM/YYYY parsing fix in `rbNormalizeDateStr()` since that column's real values aren't ISO) ~~[Offtake] Report Builder's date filter for Offtake is wired to `invoiceDate`, which is blank on 100% of rows — any date range applied to this source silently returns 0 rows, indistinguishable from "no data."~~
24. ✅ **FIXED** (same root cause as Critical #17 — format auto-detection + header widening) ~~[Offtake / Export Reports] Export/import round-trip fails entirely (0 rows saved on reimport).~~
25. ✅ **FIXED** (real pagination + `/search-summary` for an honest footer total, same pattern as Critical #9) ~~[Offtake] Default section load caps the results table/footer at 1,000 of 1,942 rows (52% shown).~~
26. ✅ **FIXED** (same root cause as Critical #16 — format auto-detection + header widening) ~~[OTC Sales / Export Reports] Export/import round-trip fails entirely (0 rows saved), while the upload UI still displays "Upload Successful".~~
27. ✅ **FIXED** (real pagination + `/search-summary` for an honest footer total, same pattern as Critical #9 / High #25) ~~[OTC Sales] Default section load truncates the results table/footer to 1,000 of 4,345 rows (23% shown) — financial impact currently masked by Critical #6, but the record count itself is already silently wrong.~~

## Medium (7)

A real mismatch/inconsistency that's visible or only affects an edge case / minority of rows.

28. ✅ **FIXED** (LEFT JOIN to `service_advisor` by `advisor_id`, with a fallback to the raw code for the 1 genuinely untracked advisor and the 5 blank-name master rows) ~~[Advisor Performance] The table shows raw advisor codes (e.g. "CJP_2089314") instead of the human name from the `service_advisor` master table, despite the section being titled "Service Advisor Performance" — no join exists in the query.~~
29. ✅ **FIXED** (chip now shows the real invoiced count 4,933, with the full 26,383-record total moved to a caption instead of being presented as "Invoices") ~~[Job Card Invoices] 81% of the "26,383 Invoices" count never actually got invoiced (no `invoice_date`/`invoice_number`) — a misleading headline count, though those rows carry $0 so there's no financial impact.~~
30. ✅ **FIXED** (NULL and '' now merge into a single "Unspecified" group at the query level — 56,926 rows, no blank badge) ~~[Revenue Summary] `billing_type = ''` (empty string, not NULL) on 10,633 rows renders as a completely blank badge in the breakdown table.~~
31. ✅ **FIXED** (visible info banner now surfaces `skippedNoDate` whenever it's nonzero — 21,469 rows currently) ~~[Sales Report] The `skippedNoDate` counter (job_card_invoice's 21,469 null-date rows) is computed by the backend but never referenced in the frontend — currently harmless since those rows all carry $0, but a genuinely silent failure path the moment a future upload produces a null-date row with a nonzero amount.~~
32. ✅ **DOCUMENTED** (confirmed genuine upstream source-data issue, not an app bug — importer reads it correctly; per your direction, added a clear code comment on `OtcSale.active`/`.closed` and the importer flagging it for future developers, no behavior change) ~~[OTC Sales] `active`/`closed` columns are constant/inconsistent with real `status` values (e.g. rows with `status='Closed'` still show `closed='N'`) — invisible today since the UI never reads these columns, but a real data-quality gap.~~
33. ✅ **FIXED** (added `DateUtil.isCellDateFormatted()` handling, same pattern already used by 3 sibling importers — code fix only, `invoice_cancel` table is currently empty in prod so no live data exists yet to re-verify end-to-end against) ~~[Invoice Cancellation] `cancel_date` is displayed as a raw, unformatted Excel serial number (e.g. `"46223.8007407407"`) instead of a real date.~~
34. ✅ **DOCUMENTED** (confirmed genuine structural data fact, not a bug — Spare Consumption's source file has no labour concept at all; per your direction, added a code comment explaining why, no behavior change) ~~[Pending Amounts] `pendingLabourAmount` is structurally always exactly $0 — same root cause as Critical #5 (`spare_consumption.labour_amount` hardcoded to 0 at import).~~

## Low (16)

Style nit, currently-hypothetical/untriggerable issue, or worth a mention but not really a "bug."

35. **[Job Card Summary]** `selectedStatusCount` is computed server-side but never read by the frontend — dead field.
36. **[Drill Down Job Cards]** A null `openDate` would be silently dropped by the date filter — currently 0 job_card rows have a null `open_date`, so untriggerable today but latent.
37. **[Drill Down Job Cards]** 61% of Closed job cards have a blank `delay_reason` and get the "missing reason" red highlight — since that's the majority state, the highlight conveys little signal.
38. **[Advisor Performance]** 1 of 10,750 job cards references an advisor code with no match at all in the `service_advisor` master list.
39. **[Job Card Invoices]** The `claimTypes` filter param is case-sensitive, inconsistent with branch/status/invoiceStatus (which lowercase both sides) — not reachable through the actual UI today.
40. **[Job Card Invoices]** `invoice_type` is a populated column but is unused anywhere in the frontend and absent from the distinct-values whitelist — dead/redundant.
41. **[Revenue Summary]** The drill-down fetches all 140,278 `spare_consumption` rows unpaginated into the browser — a performance nit, not a correctness bug.
42. **[Sales Report]** The "Total Sales" headline card sums only the backend's capped-to-24-months array — currently equals the true total (data spans only 17 months), but will silently become a partial sum once the dataset passes 24 months (~7 months from now), with no label change.
43. **[Sales Report]** Sending a non-boolean value for a source toggle returns a readable HTTP 500 instead of 400 — still loud/visible, just the wrong status code.
44. **[AMC Analysis]** Hardcoded status pill list (`Open`/`Closed`/`Cancelled`) is missing "Completed" — currently 0 AMC-eligible rows have that status, so untriggerable today.
45. **[Pending Amounts]** An invalid `scope` query param silently falls back to `scope=all` instead of rejecting the request — low impact since the UI never sends a bad value today.
46. **[Offtake]** The section's own description promises a "received/issued" breakdown, but real `movement_type` only ever contains "Receive"/"Promised" — no "Issue" value exists in the data or anywhere in the UI.
47. **[Offtake]** `line_item` is blank on 100% of rows and is part of the upsert natural key — no duplicates have occurred yet, but the key's discriminating power is reduced to just order+part.
48. **[Export Reports]** The upload-result UI always shows a generic "Skipped rows (missing JC Number)" label regardless of which entity was uploaded or its actual skip reason, and always fires an unconditional `alert("Upload Successful")` regardless of `skippedCount` — a large part of why the Critical/High import bugs above stay invisible to users.
49. **[Export Reports]** `InvoiceCancelExcelService`'s constructor takes unused `JobCardRepository`/`SpareConsumptionRepository` dependencies — dead code.
50. **[Export Reports]** All 8 export endpoints are full-table dumps that ignore any active UI filter — matches the section's own stated description ("Download the current dataset"), so not classified as a bug, just worth knowing it's not a "current view" export.

---

## Confirmed Clean

Checked explicitly as part of this audit, no issue found — listed so the coverage is visible, not just the bugs.

- **Branch Performance** — entire section: no hardcoded lists (no filter UI to diff), no filter params to silently break, and summary numbers verified exactly correct against independent SQL, including confirming no leftover raw/untranslated branch codes.
- **Sales Report** — combined monthly/yearly totals verified correct against an independent SQL union of all three sources, matching to 8 significant figures. The suspected free-text-date silent-parsing-failure bug was specifically hunted for and disproven (0 invalid dates in either `otc_sale.order_date` or `spare_consumption.invoice_date` today).
- **Revenue Summary** — the "Spare" and "Invoice" KPI cards (as opposed to "Labour", see Critical #5) are correct to the cent against independent SQL.
- **Export Reports — Warranty Claim** — export/import round-trip confirmed clean (this is the already-fixed bug from before this audit; verified it hasn't regressed).
- **Export Reports — Service Advisor** — export/import round-trip confirmed clean, all headers match.
- **Invoice Cancellation** — silent-failure edge cases (unwhitelisted field, missing param, negative pagination) all fail loudly with clear error messages.
- **AMC Analysis** — case-insensitive branch filtering and empty-filter/nonexistent-value edge cases behave correctly, no crash.
- **OTC Sales** — Location and Status filters are dynamically fetched from the DB, not hardcoded; verified no case-mismatch drift (the earlier fixed ALL-CAPS bug pattern does not recur here).
- **Offtake** — Location and Status filters likewise dynamically fetched and clean; `RB_DISTINCT_ENDPOINT_FIELDS`/`DISTINCT_VALUE_FIELDS` whitelists verified to match exactly, no drift.
- **Spare Consumption** — silent-failure edge cases (bad field name, negative page/size) all fail loudly.
