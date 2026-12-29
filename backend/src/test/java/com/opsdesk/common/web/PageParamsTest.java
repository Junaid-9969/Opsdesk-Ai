package com.opsdesk.common.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PageParamsTest {

    private static final Map<String, String> COLUMNS = new LinkedHashMap<>();

    static {
        COLUMNS.put("createdAt", "t.created_at");
        COLUMNS.put("title", "t.title");
        COLUMNS.put("priority", "t.priority");
    }

    private static PageParams parse(Integer page, Integer size, String sort) {
        return PageParams.parse(page, size, sort, COLUMNS, "createdAt", false);
    }

    private static ApiException rejected(Integer page, Integer size, String sort) {
        return assertThrows(ApiException.class, () -> parse(page, size, sort));
    }

    @Test
    void defaultsApplyWhenNothingIsSent() {
        PageParams params = parse(null, null, null);
        assertEquals(0, params.page());
        assertEquals(20, params.size());
        assertEquals("createdAt", params.sortField());
        assertEquals("t.created_at", params.sqlColumn());
        assertFalse(params.ascending());
    }

    @Test
    void aBlankSortUsesTheDefault() {
        PageParams params = parse(0, 10, "  ");
        assertEquals("createdAt", params.sortField());
        assertFalse(params.ascending());
    }

    @Test
    void theClientChoosesFieldAndDirection() {
        PageParams params = parse(2, 50, "title,asc");
        assertEquals(2, params.page());
        assertEquals(50, params.size());
        assertEquals("t.title", params.sqlColumn());
        assertTrue(params.ascending());
        assertFalse(parse(0, 10, "title, DESC").ascending());
    }

    @Test
    void aFieldWithoutDirectionKeepsTheDefaultDirection() {
        assertFalse(parse(0, 10, "priority").ascending());
        assertTrue(PageParams.parse(0, 10, "priority", COLUMNS, "createdAt", true).ascending());
    }

    @Test
    void onlyWhitelistedFieldsCanBeSortedOn() {
        ApiException ex = rejected(0, 10, "password_hash,asc");
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.code());
        assertEquals("sort", ex.fieldErrors().get(0).field());
    }

    @Test
    void sqlInjectionThroughTheSortParameterIsRejected() {
        assertEquals(ErrorCode.VALIDATION_FAILED, rejected(0, 10, "title; DROP TABLE users;--,asc").code());
        assertEquals(ErrorCode.VALIDATION_FAILED, rejected(0, 10, "t.title").code());
        assertEquals(ErrorCode.VALIDATION_FAILED, rejected(0, 10, "(select 1),asc").code());
    }

    @Test
    void theDirectionMustBeAscOrDesc() {
        assertEquals("sort", rejected(0, 10, "title,sideways").fieldErrors().get(0).field());
        assertEquals("sort", rejected(0, 10, "title;desc").fieldErrors().get(0).field());
    }

    @Test
    void pageAndSizeAreBounded() {
        assertEquals("page", rejected(-1, 10, null).fieldErrors().get(0).field());
        assertEquals("size", rejected(0, 0, null).fieldErrors().get(0).field());
        assertEquals("size", rejected(0, 101, null).fieldErrors().get(0).field());
        assertEquals(100, parse(0, 100, null).size());
        assertEquals(1, parse(0, 1, null).size());
    }

    @Test
    void theOffsetDoesNotOverflow() {
        assertEquals(75L, parse(3, 25, null).offset());
        assertEquals((long) Integer.MAX_VALUE * 100, parse(Integer.MAX_VALUE, 100, null).offset());
    }

    @Test
    void orderByAddsAStableTieBreaker() {
        assertEquals(" ORDER BY t.created_at DESC NULLS LAST, t.id DESC", parse(0, 10, null).orderBy("t.id"));
        assertEquals(" ORDER BY t.title ASC NULLS LAST, t.id ASC", parse(0, 10, "title,asc").orderBy("t.id"));
    }

    @Test
    void thePageResponseDescribesItsPage() {
        PageResponse<String> page = PageResponse.of(List.of("a", "bb"), 1, 2, 5);
        assertEquals(3, page.totalPages());
        assertEquals(5L, page.totalElements());
        assertEquals(1, page.page());
        PageResponse<String> empty = PageResponse.empty(0, 20);
        assertEquals(0, empty.totalPages());
        assertTrue(empty.content().isEmpty());
        assertEquals(List.of(1, 2), page.map(String::length).content());
        assertEquals(3, page.map(String::length).totalPages());
    }
}
