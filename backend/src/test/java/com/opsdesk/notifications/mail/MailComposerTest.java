package com.opsdesk.notifications.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MailComposerTest {

    private static final UUID TICKET = UUID.fromString("00000000-0000-4000-8000-0000000000aa");

    @Test
    void aMessageHasASubjectABodyAndALinkToTheTicket() {
        MailComposer.Message m = MailComposer.compose("no-reply@desk.example.com", "ann@example.com",
                "Ticket OPS-000042 was resolved", "Please confirm that it works for you: Printer jam",
                TICKET, "https://desk.example.com");
        assertEquals("no-reply@desk.example.com", m.from());
        assertEquals("ann@example.com", m.to());
        assertEquals("[OpsDesk] Ticket OPS-000042 was resolved", m.subject());
        assertTrue(m.text().startsWith("Please confirm that it works for you: Printer jam\n\n"));
        assertTrue(m.text().contains("Open the ticket: https://desk.example.com/tickets/" + TICKET + "\n"));
        assertTrue(m.text().contains("notification settings"));
    }

    @Test
    void trailingSlashesInTheBaseUrlDoNotDoubleUp() {
        MailComposer.Message m = MailComposer.compose("a@b", "c@d", "t", "b", TICKET, "https://desk.example.com//");
        assertTrue(m.text().contains("https://desk.example.com/tickets/" + TICKET));
        assertFalse(m.text().contains("//tickets"));
    }

    @Test
    void withoutABaseUrlOrTicketThereIsNoLink() {
        assertFalse(MailComposer.compose("a@b", "c@d", "t", "b", TICKET, " ").text().contains("Open the ticket"));
        assertFalse(MailComposer.compose("a@b", "c@d", "t", "b", null, "https://x").text().contains("Open the ticket"));
        assertFalse(MailComposer.compose("a@b", "c@d", "t", "b", TICKET, null).text().contains("Open the ticket"));
    }

    @Test
    void lineBreaksCannotInjectHeaders() {
        MailComposer.Message m = MailComposer.compose("a@b", "c@d", "Hello\r\nBcc: evil@example.org", "line one\nline two",
                TICKET, "https://x");
        assertFalse(m.subject().contains("\n") || m.subject().contains("\r"));
        assertEquals("[OpsDesk] Hello Bcc: evil@example.org", m.subject());
        assertTrue(m.text().startsWith("line one line two"));
    }

    @Test
    void emptyTextIsHandled() {
        MailComposer.Message m = MailComposer.compose("a@b", "c@d", null, null, null, null);
        assertEquals("[OpsDesk] ", m.subject());
        assertTrue(m.text().contains("--"));
    }
}
