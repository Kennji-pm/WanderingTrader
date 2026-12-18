package org.kennji.wanderingtrader.util;

import java.util.Collection;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

public final class IdMatcher {
    private IdMatcher() {}

    public static <T> T uniquePrefix(String input, Collection<T> values, Function<T, UUID> idExtractor) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String needle = input.trim().toLowerCase(Locale.ROOT);
        T match = null;
        for (T value : values) {
            String id = idExtractor.apply(value).toString().toLowerCase(Locale.ROOT);
            if (id.equals(needle)) {
                return value;
            }
            if (id.startsWith(needle)) {
                if (match != null) {
                    return null;
                }
                match = value;
            }
        }
        return match;
    }

    public static <T> T bySlugOrId(String input, Collection<T> values,
                                   Function<T, String> slugExtractor,
                                   Function<T, UUID> idExtractor) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String needle = input.trim().toLowerCase(Locale.ROOT);
        for (T value : values) {
            String slug = slugExtractor.apply(value);
            if (slug != null && slug.equalsIgnoreCase(needle)) {
                return value;
            }
        }
        T prefixSlug = null;
        for (T value : values) {
            String slug = slugExtractor.apply(value);
            if (slug != null && slug.toLowerCase(Locale.ROOT).startsWith(needle)) {
                if (prefixSlug != null) {
                    prefixSlug = null;
                    break;
                }
                prefixSlug = value;
            }
        }
        if (prefixSlug != null) {
            return prefixSlug;
        }
        return uniquePrefix(needle, values, idExtractor);
    }

    public static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }
}
