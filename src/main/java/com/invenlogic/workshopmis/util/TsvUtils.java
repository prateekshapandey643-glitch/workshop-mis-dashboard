package com.invenlogic.workshopmis.util;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Helper for reading delimited text exports: the tab-delimited, UTF-16
 * encoded CSVs (OTC, Offtake) that TM's SAP-style portal produces, as well
 * as plain comma-CSVs used as a fallback when a file that's supposed to be
 * an .xlsx turns out to actually be a CSV (or vice versa).
 */
public final class TsvUtils {

    private TsvUtils() {
    }

    /** Splits a tab-delimited line, stripping optional surrounding double quotes from each field. */
    public static List<String> splitLine(String line) {
        return splitLine(line, '\t');
    }

    /** Splits a line on the given delimiter, stripping optional surrounding double quotes from each field. */
    public static List<String> splitLine(String line, char delimiter) {
        List<String> fields = new ArrayList<>();
        for (String raw : line.split(java.util.regex.Pattern.quote(String.valueOf(delimiter)), -1)) {
            String f = raw;
            if (f.length() >= 2 && f.startsWith("\"") && f.endsWith("\"")) {
                f = f.substring(1, f.length() - 1);
            }
            fields.add(f.trim());
        }
        return fields;
    }

    /** Sniffs UTF-16 (LE/BE) BOM vs UTF-8 (with or without BOM) from the raw file bytes. */
    public static Charset detectCharset(byte[] bytes) {
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return StandardCharsets.UTF_16LE;
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return StandardCharsets.UTF_16BE;
        }
        return StandardCharsets.UTF_8;
    }

    /** Picks tab or comma as the delimiter based on which appears more often in the header line. */
    public static char detectDelimiter(String headerLine) {
        long tabs = headerLine.chars().filter(c -> c == '\t').count();
        long commas = headerLine.chars().filter(c -> c == ',').count();
        return tabs > commas ? '\t' : ',';
    }

    /** Parses a "Rs.1,234.56" style currency string into a double. Returns 0 if unparsable. */
    public static double parseCurrency(String value) {
        if (value == null || value.isBlank()) return 0.0;
        String cleaned = value.replaceAll("[^0-9.\\-]", "");
        if (cleaned.isBlank() || cleaned.equals("-")) return 0.0;
        try {
            return Double.parseDouble(cleaned);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    public static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    private static final DateTimeFormatter[] DATE_FORMATS = {
        DateTimeFormatter.ISO_LOCAL_DATE,               // yyyy-MM-dd
        DateTimeFormatter.ofPattern("dd-MM-yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ofPattern("MM/dd/yyyy"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd"),
    };

    /**
     * Parses a date string of unknown/varying format (source exports store
     * dates as plain text in several different layouts) into a LocalDate.
     * Tries a handful of common formats and also strips any trailing time
     * component (e.g. "2026-05-01T10:30:00" or "2026-05-01 10:30:00").
     * Returns null if nothing matches, rather than throwing.
     */
    public static LocalDate parseFlexibleDate(String value) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim();
        int tIdx = v.indexOf('T');
        if (tIdx > 0) v = v.substring(0, tIdx);
        int spaceIdx = v.indexOf(' ');
        if (spaceIdx > 0) v = v.substring(0, spaceIdx);
        for (DateTimeFormatter fmt : DATE_FORMATS) {
            try {
                return LocalDate.parse(v, fmt);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        return null;
    }

    /**
     * Splits a list into fixed-size chunks. Used to keep JDBC "IN (...)" lookup
     * queries under Postgres/JDBC's ~65,535 bind-parameter limit when upserting
     * very large uploads (tens of thousands of rows) - a single unbatched IN
     * clause over the whole file can otherwise throw "PreparedStatement can
     * have at most 65,535 parameters".
     */
    public static <T> List<List<T>> chunk(List<T> list, int size) {
        List<List<T>> chunks = new ArrayList<>();
        for (int i = 0; i < list.size(); i += size) {
            chunks.add(list.subList(i, Math.min(i + size, list.size())));
        }
        return chunks;
    }

    // JC Numbers / Order Numbers encode the branch as their 3rd "-"-separated
    // segment, e.g. "JC-ShrBsr-IP1-2425-000001" -> "IP1" (the 2nd segment,
    // "ShrBsr", is a constant dealer code shared by every branch, not the
    // branch itself - this used to be picked by mistake). This maps that raw
    // code to the human-readable city/branch name for display and filtering.
    private static final java.util.Map<String, String> BRANCH_CODE_NAMES = java.util.Map.of(
        "IP1", "Indore",
        "BP2", "Bhopal",
        "EP1", "Ujjain",
        "AA1", "Ashta"
    );

    /**
     * Translates a raw branch code (e.g. "IP1") into its friendly city name
     * (e.g. "Indore"). Unknown codes are returned unchanged so nothing breaks
     * if a new branch code shows up that isn't in the map yet.
     */
    public static String resolveLocation(String code) {
        if (code == null || code.isBlank()) return null;
        String key = code.trim().toUpperCase();
        return BRANCH_CODE_NAMES.getOrDefault(key, code.trim());
    }

    /**
     * Derives the branch/location from a JC Number or Order Number of the form
     * "<prefix>-<dealer code>-<branch code>-<year>-<seq>" (parts[2] is the real
     * branch code - parts[1] is a constant dealer code shared by every branch).
     * This is the same logic each upload service's own private deriveBranch()
     * method uses - kept here as a public, reusable copy so the one-time branch
     * backfill (AdminController.backfillBranches) can re-derive branch for rows
     * that were imported before the parts[1]-vs-parts[2] fix, without needing
     * the original Excel file re-uploaded.
     */
    public static String deriveBranchFromKey(String key) {
        if (key == null || key.isBlank()) return null;
        String[] parts = key.split("-");
        return parts.length > 2 ? resolveLocation(parts[2]) : null;
    }

    // Legacy rows imported before the parts[1]-vs-parts[2] deriveBranch fix can
    // be stuck with branch permanently set to one of these raw, untranslated
    // codes (the constant dealer code itself, or a branch code that was
    // captured but never passed through resolveLocation) instead of null or
    // blank - so a plain "branch IS NULL" backfill query never catches them,
    // and they keep showing up as e.g. "ShrBsr" in every Location filter
    // instead of "Ashta". AdminController.backfillBranches() uses this to
    // find and re-derive these rows too, not just the null/blank ones.
    private static final java.util.Set<String> BAD_BRANCH_VALUES = java.util.Set.of(
        "ShrBsr", "IP1", "BP2", "EP1", "AA1"
    );

    public static boolean isBadBranchValue(String branch) {
        if (branch == null || branch.isBlank()) return true;
        String trimmed = branch.trim();
        for (String bad : BAD_BRANCH_VALUES) {
            if (bad.equalsIgnoreCase(trimmed)) return true;
        }
        return false;
    }

    // Spare Consumption's invoice_number encodes branch completely differently
    // from every other entity's JC/Order Number ("<type letter><SHR><2-letter
    // code>...", e.g. "ISHRIN2627001270" -> "IN" -> Indore) rather than the
    // BRANCH_CODE_NAMES 3-char-code-plus-digit scheme every JC/Order Number
    // uses. Needed because ~40% of real spare_consumption rows have a blank
    // or literal-placeholder ("Unspecified") JC/Order Number that
    // deriveBranchFromKey can't parse at all, even though the same rows'
    // invoice_number carries perfectly good branch information. Empirically
    // validated against every one of the table's 83,352 already-correctly-
    // branched rows before adding this (100% agreement, 0 conflicts) - see
    // audit_findings.md Critical #11. Deliberately returns null (not a guess)
    // for any prefix not in this validated map, rather than risk mislabeling
    // a row from a source pattern never actually observed.
    private static final java.util.Map<String, String> SPARE_INVOICE_PREFIX_BRANCH = java.util.Map.of(
        "IN", "Indore",
        "HO", "Bhopal",
        "AA", "Ujjain"
    );

    public static String deriveBranchFromSpareInvoiceNumber(String invoiceNumber) {
        if (invoiceNumber == null || invoiceNumber.length() < 6) return null;
        if (!"SHR".equalsIgnoreCase(invoiceNumber.substring(1, 4))) return null;
        String code = invoiceNumber.substring(4, 6).toUpperCase();
        return SPARE_INVOICE_PREFIX_BRANCH.get(code);
    }

    /**
     * Title-cases a string (e.g. "INDORE" -> "Indore", "NEW DELHI" -> "New
     * Delhi") - splits on whitespace/hyphen so multi-word values capitalize
     * correctly. Used to normalize ServiceAdvisor.location, which (unlike
     * every other entity's branch field, already normalized via
     * resolveLocation() above) is read straight from the source export with
     * no normalization at all - and that export happens to store it in ALL
     * CAPS, inconsistent with the Title Case every other Location filter in
     * this app uses. Idempotent - already-correct input passes through
     * unchanged, so this is safe to re-apply on every import/backfill.
     */
    public static String toTitleCase(String value) {
        if (value == null || value.isBlank()) return value;
        String trimmed = value.trim();
        StringBuilder result = new StringBuilder(trimmed.length());
        boolean capitalizeNext = true;
        for (char c : trimmed.toCharArray()) {
            if (Character.isWhitespace(c) || c == '-') {
                capitalizeNext = true;
                result.append(c);
            } else if (capitalizeNext) {
                result.append(Character.toUpperCase(c));
                capitalizeNext = false;
            } else {
                result.append(Character.toLowerCase(c));
            }
        }
        return result.toString();
    }
}
