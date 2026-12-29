package com.opsdesk.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringWriter;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void plainTextIsWrittenUnchanged() {
        assertEquals("printer", CsvWriter.cell("printer"));
    }

    @Test
    void nullBecomesAnEmptyCell() {
        assertEquals("", CsvWriter.cell(null));
    }

    @Test
    void cellsContainingACommaAQuoteOrALineBreakAreQuoted() {
        assertEquals("\"a,b\"", CsvWriter.cell("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", CsvWriter.cell("say \"hi\""));
        assertEquals("\"line1\nline2\"", CsvWriter.cell("line1\nline2"));
    }

    @Test
    void textThatCouldBeAFormulaIsPrefixedWithASingleQuote() {
        assertEquals("'=SUM(A1:A9)", CsvWriter.cell("=SUM(A1:A9)"));
        assertEquals("'+1234", CsvWriter.cell("+1234"));
        assertEquals("'-cmd", CsvWriter.cell("-cmd"));
        assertEquals("'@user", CsvWriter.cell("@user"));
        assertEquals("'\tTab", CsvWriter.cell("\tTab"));
    }

    @Test
    void aFormulaThatAlsoNeedsQuotingIsNeutralisedAndQuoted() {
        assertEquals("\"'=HYPERLINK(\"\"http://x\"\",\"\"y\"\")\"", CsvWriter.cell("=HYPERLINK(\"http://x\",\"y\")"));
    }

    @Test
    void numbersAreNotNeutralisedEvenWhenNegative() {
        assertEquals("-5", CsvWriter.cell(-5));
        assertEquals("12.5", CsvWriter.cell(12.5));
        assertEquals("true", CsvWriter.cell(true));
    }

    @Test
    void aNegativeNumberWrittenAsTextIsNeutralisedBecauseItIsUserControlled() {
        assertEquals("'-5", CsvWriter.cell("-5"));
    }

    @Test
    void instantsAreWrittenInIsoFormat() {
        assertEquals("2026-03-01T09:30:00Z", CsvWriter.cell(Instant.parse("2026-03-01T09:30:00Z")));
    }

    @Test
    void collectionsAreJoinedWithSemicolons() {
        assertEquals("vpn; wifi", CsvWriter.cell(List.of("vpn", "wifi")));
    }

    @Test
    void aRowEndsWithCrLf() {
        assertEquals("OPS-000001,\"Reset, please\",3\r\n", CsvWriter.row("OPS-000001", "Reset, please", 3));
    }

    @Test
    void theWriterAppendsOneRecordPerCall() {
        StringWriter target = new StringWriter();
        CsvWriter csv = new CsvWriter(target);
        csv.writeRow("id", "title");
        csv.writeRow(1, "=bad");
        assertEquals("id,title\r\n1,'=bad\r\n", target.toString());
    }
}
