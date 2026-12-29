package com.opsdesk.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.common.error.FieldErrorDto;
import com.opsdesk.config.OpsDeskProperties;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

    private static final String EMAIL = "jane.doe@example.com";

    static OpsDeskProperties propertiesWith(int minLength, int maxFailures, Duration window) {
        return new OpsDeskProperties(
                new OpsDeskProperties.Security(List.of("http://localhost:4200"), 4, minLength, maxFailures, window, false),
                null, null, null, null, null, null);
    }

    private final PasswordPolicy policy = new PasswordPolicy(propertiesWith(10, 5, Duration.ofMinutes(15)));

    @Test
    void aReasonablePasswordIsAccepted() {
        assertEquals(List.of(), policy.violations("Sup3r-secret-phrase", EMAIL));
        assertDoesNotThrow(() -> policy.require("Sup3r-secret-phrase", EMAIL, "newPassword"));
    }

    @Test
    void aMissingPasswordIsRejected() {
        assertEquals(List.of("A password is required."), policy.violations(null, EMAIL));
        assertEquals(List.of("A password is required."), policy.violations("", EMAIL));
    }

    @Test
    void tooShortPasswordsAreRejected() {
        assertEquals(List.of("Use at least 10 characters."), policy.violations("abc123xyz", EMAIL));
        assertEquals(List.of(), policy.violations("abc123xyz9", EMAIL));
    }

    @Test
    void aLetterAndANumberAreRequired() {
        assertEquals(List.of("Include at least one number."), policy.violations("onlylettershere", EMAIL));
        assertEquals(List.of("Include at least one letter."), policy.violations("123456789012", EMAIL));
    }

    @Test
    void thePasswordMustNotContainTheEmailName() {
        List<String> problems = policy.violations("Jane.Doe-2026!", EMAIL);
        assertEquals(List.of("Do not use your e-mail name in your password."), problems);
    }

    @Test
    void veryShortEmailNamesAreNotCheckedAsTheyWouldRejectInnocentPasswords() {
        assertEquals(List.of(), policy.violations("bob-Secret-2026", "bob@example.com"));
    }

    @Test
    void notoriousPasswordsAreRejectedRegardlessOfCase() {
        assertEquals(List.of("This password is far too common."), policy.violations("letmein123", EMAIL));
        assertEquals(List.of("This password is far too common."), policy.violations("LetMeIn123", EMAIL));
        assertEquals(List.of("This password is far too common."), policy.violations("OpsDesk123", EMAIL));
    }

    @Test
    void bcryptsSeventyTwoByteLimitIsEnforcedNotSilentlyApplied() {
        String exactly72 = "a1" + "x".repeat(70);
        String tooLong = "a1" + "x".repeat(71);
        assertEquals(List.of(), policy.violations(exactly72, EMAIL));
        assertEquals(List.of("Use at most 72 bytes (about 72 ordinary characters)."), policy.violations(tooLong, EMAIL));
    }

    @Test
    void theByteLimitCountsMultiByteCharacters() {
        String password = "é".repeat(40) + "1"; // 41 characters but 81 bytes in UTF-8
        assertEquals(List.of("Use at most 72 bytes (about 72 ordinary characters)."), policy.violations(password, EMAIL));
    }

    @Test
    void severalProblemsAreReportedTogether() {
        List<String> problems = policy.violations("short", EMAIL);
        assertTrue(problems.contains("Use at least 10 characters."));
        assertTrue(problems.contains("Include at least one number."));
        assertEquals(2, problems.size());
    }

    @Test
    void requireThrowsAValidationErrorOnTheNamedField() {
        ApiException ex = assertThrows(ApiException.class, () -> policy.require("short", EMAIL, "newPassword"));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.code());
        assertEquals(2, ex.fieldErrors().size());
        for (FieldErrorDto error : ex.fieldErrors()) {
            assertEquals("newPassword", error.field());
        }
    }

    @Test
    void theConfiguredMinimumNeverDropsBelowEight() {
        assertEquals(8, new PasswordPolicy(propertiesWith(4, 5, Duration.ofMinutes(15))).minLength());
        assertEquals(12, new PasswordPolicy(propertiesWith(12, 5, Duration.ofMinutes(15))).minLength());
    }

    @Test
    void theDescriptionMentionsTheMinimumLength() {
        assertTrue(policy.description().contains("10 characters"));
    }
}
