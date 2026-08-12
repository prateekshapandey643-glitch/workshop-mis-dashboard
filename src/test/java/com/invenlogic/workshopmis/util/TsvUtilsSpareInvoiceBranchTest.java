package com.invenlogic.workshopmis.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Regression coverage for audit_findings.md Critical #11: Spare Consumption's
 * invoice_number encodes branch via a completely different scheme from every
 * other entity's JC/Order Number - validated against all 83,352
 * already-correctly-branched rows in the real table (100% agreement) before
 * being added, see TsvUtils.deriveBranchFromSpareInvoiceNumber's own comment.
 */
class TsvUtilsSpareInvoiceBranchTest {

    @Test
    void resolvesAllThreeValidatedCodes() {
        assertEquals("Indore", TsvUtils.deriveBranchFromSpareInvoiceNumber("ISHRIN2627001270"));
        assertEquals("Indore", TsvUtils.deriveBranchFromSpareInvoiceNumber("CSHRIN2526010892"));
        assertEquals("Indore", TsvUtils.deriveBranchFromSpareInvoiceNumber("DSHRIN2627001819"));
        assertEquals("Bhopal", TsvUtils.deriveBranchFromSpareInvoiceNumber("ISHRHO2526003540"));
        assertEquals("Bhopal", TsvUtils.deriveBranchFromSpareInvoiceNumber("CSHRHO2627002191"));
        assertEquals("Ujjain", TsvUtils.deriveBranchFromSpareInvoiceNumber("ISHRAA2526009923"));
    }

    @Test
    void isCaseInsensitiveOnBothTheShrMarkerAndTheCityCode() {
        assertEquals("Indore", TsvUtils.deriveBranchFromSpareInvoiceNumber("ishrin2627001270"));
    }

    @Test
    void returnsNullRatherThanGuessingForAnUnvalidatedCode() {
        assertNull(TsvUtils.deriveBranchFromSpareInvoiceNumber("ISHRZZ2627001270"));
    }

    @Test
    void returnsNullForTheGenuinelyUnrecoverableRealFormats() {
        // The literal "Unspecified"-key subset's invoice numbers.
        assertNull(TsvUtils.deriveBranchFromSpareInvoiceNumber("1-206794939321"));
        // Too short to even have a position 4-6.
        assertNull(TsvUtils.deriveBranchFromSpareInvoiceNumber("ISHR"));
        assertNull(TsvUtils.deriveBranchFromSpareInvoiceNumber(null));
    }
}
