package com.opsdesk.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FlatJsonTest {

    @Test
    void nothingToWriteGivesAnEmptyObject() {
        assertEquals("{}", FlatJson.write(null));
        assertEquals("{}", FlatJson.write(Map.of()));
    }

    @Test
    void writtenDetailsReadBackUnchangedAndInOrder() {
        Map<String, String> details = new LinkedHashMap<>();
        details.put("from", "NEW");
        details.put("to", "TRIAGED");
        details.put("reason", "needs \"quotes\", a comma and ünïcode ✓");
        Map<String, String> read = FlatJson.read(FlatJson.write(details));
        assertEquals(details, read);
        assertEquals(List.of("from", "to", "reason"), new ArrayList<>(read.keySet()));
    }

    @Test
    void nullKeysAndValuesAreSkipped() {
        Map<String, String> details = new LinkedHashMap<>();
        details.put("keep", "yes");
        details.put("drop", null);
        details.put(null, "no key");
        assertEquals(Map.of("keep", "yes"), FlatJson.read(FlatJson.write(details)));
    }

    @Test
    void longValuesAreTruncatedSoTheHistoryStaysCompact() {
        String value = "x".repeat(1000);
        String stored = FlatJson.read(FlatJson.write(Map.of("note", value))).get("note");
        assertEquals(300, stored.length());
        assertTrue(stored.endsWith("…"));
    }

    @Test
    void unreadableInputNeverBreaksAListEndpoint() {
        assertEquals(Map.of(), FlatJson.read(null));
        assertEquals(Map.of(), FlatJson.read(""));
        assertEquals(Map.of(), FlatJson.read("   "));
        assertEquals(Map.of(), FlatJson.read("not json"));
        assertEquals(Map.of(), FlatJson.read("[1, 2, 3]"));
        assertEquals(Map.of(), FlatJson.read("{\"a\": {\"nested\": true}}"));
    }

    @Test
    void scalarValuesAreReadAsStrings() {
        assertEquals(Map.of("count", "3", "ok", "true"), FlatJson.read("{\"count\": 3, \"ok\": true}"));
    }
}
