package org.clockworx.bookcase.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for canonical, custom, default, and legacy table-prefix resolution.
 */
class TablePrefixResolverTest {

    @Test
    void missingKeys_useDefaultPrefix() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(false, null, false, null);

        assertEquals(TablePrefixResolver.DEFAULT_PREFIX, resolution.prefix());
        assertFalse(resolution.usedLegacyKey());
        assertFalse(resolution.legacyKeyPresent());
    }

    @Test
    void canonicalKey_usesCustomPrefix() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(true, "library_", false, null);

        assertEquals("library_", resolution.prefix());
        assertFalse(resolution.usedLegacyKey());
    }

    @Test
    void canonicalDefaultPrefix_isPreserved() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(true, "bookcase_", false, null);

        assertEquals("bookcase_", resolution.prefix());
        assertFalse(resolution.usedLegacyKey());
    }

    @Test
    void blankCanonicalKey_fallsBackToDefault() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(true, "   ", false, null);

        assertEquals(TablePrefixResolver.DEFAULT_PREFIX, resolution.prefix());
        assertFalse(resolution.usedLegacyKey());
    }

    @Test
    void legacyKey_isAcceptedWhenCanonicalKeyIsAbsent() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(false, null, true, "legacy_");

        assertEquals("legacy_", resolution.prefix());
        assertTrue(resolution.usedLegacyKey());
        assertTrue(resolution.legacyKeyPresent());
    }

    @Test
    void canonicalKey_winsOverLegacyKey() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(true, "canonical_", true, "legacy_");

        assertEquals("canonical_", resolution.prefix());
        assertFalse(resolution.usedLegacyKey());
        assertTrue(resolution.legacyKeyPresent());
    }

    @Test
    void blankCanonicalKey_fallsBackToLegacyKey() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(true, "", true, "legacy_");

        assertEquals("legacy_", resolution.prefix());
        assertTrue(resolution.usedLegacyKey());
    }

    @Test
    void valuesAreTrimmed() {
        TablePrefixResolver.Resolution resolution =
                TablePrefixResolver.resolve(true, "  custom_  ", false, null);

        assertEquals("custom_", resolution.prefix());
    }
}
