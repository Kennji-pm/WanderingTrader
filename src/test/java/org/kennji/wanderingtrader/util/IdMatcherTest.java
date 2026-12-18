package org.kennji.wanderingtrader.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IdMatcherTest {
    private record Entry(UUID id, String slug) {}

    @Test
    void uniquePrefixMatchesExactAndUniquePrefix() {
        UUID first = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID second = UUID.fromString("11112222-2222-2222-2222-222222222222");
        List<Entry> entries = List.of(new Entry(first, "alchemist"), new Entry(second, "astral"));

        assertEquals(first, IdMatcher.uniquePrefix(first.toString(), entries, Entry::id).id());
        assertEquals(second, IdMatcher.uniquePrefix("11112", entries, Entry::id).id());
        assertNull(IdMatcher.uniquePrefix("1111", entries, Entry::id));
        assertNull(IdMatcher.uniquePrefix(" ", entries, Entry::id));
    }

    @Test
    void bySlugOrIdMatchesSlugPrefixAndFallbackId() {
        UUID first = UUID.fromString("aaaaaaaa-1111-1111-1111-111111111111");
        UUID second = UUID.fromString("bbbbbbbb-2222-2222-2222-222222222222");
        List<Entry> entries = List.of(new Entry(first, "traveling_alchemist"), new Entry(second, "traveling_smith"));

        assertEquals(first, IdMatcher.bySlugOrId("traveling_alchemist", entries, Entry::slug, Entry::id).id());
        assertEquals(second, IdMatcher.bySlugOrId("traveling_s", entries, Entry::slug, Entry::id).id());
        assertNull(IdMatcher.bySlugOrId("traveling_", entries, Entry::slug, Entry::id));
        assertEquals(first, IdMatcher.bySlugOrId("aaaaaaaa", entries, Entry::slug, Entry::id).id());
        assertEquals("aaaaaaaa", IdMatcher.shortId(first));
    }
}
