package com.opsdesk.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.settings.SettingDefinition.Group;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class SettingDefinitionTest {

    private static final SettingDefinition FLAG = SettingDefinition.bool("x.flag", Group.GENERAL, "A flag.", true);
    private static final SettingDefinition DAYS = SettingDefinition.integer("x.days", Group.WORKFLOW, "Days.", 7, 0, 90);
    private static final SettingDefinition NAME = SettingDefinition.string("x.name", Group.GENERAL, "Name.", "OpsDesk", 20,
            Pattern.compile("[A-Za-z0-9 ._-]+"));

    private static void assertRejected(SettingDefinition definition, String value) {
        ApiException ex = assertThrows(ApiException.class, () -> definition.normalize(value), "value: " + value);
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.code());
        assertEquals("value", ex.fieldErrors().get(0).field());
    }

    // ---- booleans --------------------------------------------------------------------------

    @Test
    void booleansAcceptOnlyTrueAndFalse() {
        assertEquals("true", FLAG.normalize("true"));
        assertEquals("false", FLAG.normalize(" false "));
        assertRejected(FLAG, "yes");
        assertRejected(FLAG, "TRUE");
        assertRejected(FLAG, "");
        assertRejected(FLAG, null);
    }

    // ---- integers --------------------------------------------------------------------------

    @Test
    void integersAreCheckedAgainstTheirRange() {
        assertEquals("0", DAYS.normalize("0"));
        assertEquals("90", DAYS.normalize("90"));
        assertEquals("7", DAYS.normalize(" 07 "));
        assertRejected(DAYS, "-1");
        assertRejected(DAYS, "91");
        assertRejected(DAYS, "7.5");
        assertRejected(DAYS, "seven");
        assertRejected(DAYS, "");
        assertRejected(DAYS, "99999999999999999999");
    }

    // ---- strings ---------------------------------------------------------------------------

    @Test
    void stringsAreCheckedForLengthAndCharacters() {
        assertEquals("Acme IT", NAME.normalize("  Acme IT "));
        assertRejected(NAME, "x".repeat(21));
        assertRejected(NAME, "<script>");
        assertEquals("", NAME.normalize(""));
        assertEquals("", NAME.normalize(null));
    }

    // ---- the real definitions ------------------------------------------------------------------

    private static Set<String> declaredKeys() throws IllegalAccessException {
        Set<String> keys = new HashSet<>();
        for (Field field : SettingKeys.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                keys.add((String) field.get(null));
            }
        }
        return keys;
    }

    @Test
    void everyDeclaredKeyHasADefinition() throws Exception {
        for (String key : declaredKeys()) {
            assertTrue(SettingDefinitions.exists(key), key);
            assertNotNull(SettingDefinitions.get(key), key);
        }
        assertEquals(13, declaredKeys().size());
        assertEquals(13, SettingDefinitions.all().size());
    }

    @Test
    void everyDefaultValueIsValidAccordingToItsOwnRules() throws Exception {
        for (String key : declaredKeys()) {
            SettingDefinition definition = SettingDefinitions.get(key);
            assertEquals(definition.defaultValue(), definition.normalize(definition.defaultValue()),
                    "default of " + key + " must be valid");
        }
    }

    @Test
    void anUnknownSettingIsNotFound() {
        assertFalse(SettingDefinitions.exists("no.such.setting"));
        ApiException ex = assertThrows(ApiException.class, () -> SettingDefinitions.get("no.such.setting"));
        assertEquals(ErrorCode.NOT_FOUND, ex.code());
    }

    @Test
    void aiSettingsAreNotOnTheGeneralSettingsPage() {
        assertFalse(SettingDefinitions.editable().isEmpty());
        for (SettingDefinition definition : SettingDefinitions.editable()) {
            assertTrue(definition.group() != Group.AI, definition.key());
        }
        assertTrue(SettingDefinitions.editable().stream().anyMatch(d -> d.key().equals(SettingKeys.REOPEN_WINDOW_DAYS)));
        assertTrue(SettingDefinitions.editable().stream().noneMatch(d -> d.key().equals(SettingKeys.AI_ENABLED)));
    }

    @Test
    void workflowDefaultsMatchTheDocumentedBehaviour() {
        assertEquals("7", SettingDefinitions.get(SettingKeys.REOPEN_WINDOW_DAYS).defaultValue());
        assertEquals("5", SettingDefinitions.get(SettingKeys.AUTO_CLOSE_AFTER_DAYS).defaultValue());
        assertEquals("true", SettingDefinitions.get(SettingKeys.AI_ENABLED).defaultValue());
        assertEquals("10", SettingDefinitions.get(SettingKeys.AI_LIMIT_PER_MINUTE).defaultValue());
        assertEquals("100", SettingDefinitions.get(SettingKeys.AI_LIMIT_PER_DAY).defaultValue());
    }
}
