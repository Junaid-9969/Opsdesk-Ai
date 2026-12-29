package com.opsdesk.security;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.FieldErrorDto;
import com.opsdesk.common.util.Texts;
import com.opsdesk.config.OpsDeskProperties;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The password rules, applied everywhere a password is chosen (change password, administrator-created accounts,
 * password reset, bootstrap administrator, demo seeder).
 *
 * <p>Rules: at least {@code password-min-length} characters (default 10), at most 72 bytes (the limit of bcrypt,
 * enforced instead of silently truncating), containing a letter and a digit, not built from the account's e-mail
 * name, and not one of a handful of notorious passwords. Length matters more than composition, which is why
 * there are no further "special character" rules.
 */
@Component
public class PasswordPolicy {

    public static final int MAX_BYTES = 72;

    private static final Set<String> COMMON = Set.of(
            "password", "password1", "passw0rd", "qwertyuiop", "1234567890", "12345678910", "letmein123",
            "welcome123", "administrator", "iloveyou123", "changeme123", "opsdesk123");

    private final int minLength;

    public PasswordPolicy(OpsDeskProperties properties) {
        this.minLength = Math.max(8, properties.security().passwordMinLength());
    }

    public int minLength() {
        return minLength;
    }

    /** One-sentence description for the UI and /meta/config. */
    public String description() {
        return "At least " + minLength + " characters, including a letter and a number. "
                + "Avoid your e-mail name and common passwords.";
    }

    /** The reasons the password is unacceptable; empty when it is fine. */
    public List<String> violations(String password, String email) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.isEmpty()) {
            problems.add("A password is required.");
            return problems;
        }
        if (password.codePointCount(0, password.length()) < minLength) {
            problems.add("Use at least " + minLength + " characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            problems.add("Use at most " + MAX_BYTES + " bytes (about 72 ordinary characters).");
        }
        if (password.chars().noneMatch(Character::isLetter)) {
            problems.add("Include at least one letter.");
        }
        if (password.chars().noneMatch(Character::isDigit)) {
            problems.add("Include at least one number.");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        String localPart = Texts.emailLocalPart(email).toLowerCase(Locale.ROOT);
        if (localPart.length() >= 4 && lower.contains(localPart)) {
            problems.add("Do not use your e-mail name in your password.");
        }
        if (COMMON.contains(lower)) {
            problems.add("This password is far too common.");
        }
        return problems;
    }

    /** Throws a VALIDATION_FAILED error on {@code field} when the password is unacceptable. */
    public void require(String password, String email, String field) {
        List<String> problems = violations(password, email);
        if (!problems.isEmpty()) {
            throw ApiException.validation(problems.stream().map(message -> new FieldErrorDto(field, message)).toList());
        }
    }
}
