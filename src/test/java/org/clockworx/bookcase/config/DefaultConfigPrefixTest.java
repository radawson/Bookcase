package org.clockworx.bookcase.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * Confirms the shipped default config uses the canonical table-prefix key,
 * and that Paper-style defaults do not hide a legacy {@code database.prefix}.
 */
class DefaultConfigPrefixTest {

    @Test
    void defaultConfig_declaresCanonicalTablePrefix() throws Exception {
        try (InputStream input = DefaultConfigPrefixTest.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(input, "Default config.yml must be packaged with the plugin");
            YamlConfiguration config = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(input, StandardCharsets.UTF_8));

            assertTrue(config.contains(TablePrefixResolver.CANONICAL_KEY));
            assertEquals(TablePrefixResolver.DEFAULT_PREFIX,
                    config.getString(TablePrefixResolver.CANONICAL_KEY));
            assertFalse(config.contains(TablePrefixResolver.LEGACY_KEY));
        }
    }

    @Test
    void jarDefaults_doNotHideLegacyPrefix() throws Exception {
        YamlConfiguration defaults = loadShippedDefaults();
        YamlConfiguration config = new YamlConfiguration();
        config.setDefaults(defaults);
        config.set(TablePrefixResolver.LEGACY_KEY, "legacy_");

        // Paper's contains(path) includes jar defaults, which is why load()
        // must ignore defaults when deciding whether the canonical key is set.
        assertTrue(config.contains(TablePrefixResolver.CANONICAL_KEY));
        assertFalse(config.contains(TablePrefixResolver.CANONICAL_KEY, true));
        assertTrue(config.contains(TablePrefixResolver.LEGACY_KEY, true));

        TablePrefixResolver.Resolution resolution = PluginConfig.resolveTablePrefix(config);
        assertEquals("legacy_", resolution.prefix());
        assertTrue(resolution.usedLegacyKey());
        assertTrue(resolution.legacyKeyPresent());
    }

    @Test
    void jarDefaults_canonicalKeyStillWinsWhenSetInFile() throws Exception {
        YamlConfiguration defaults = loadShippedDefaults();
        YamlConfiguration config = new YamlConfiguration();
        config.setDefaults(defaults);
        config.set(TablePrefixResolver.CANONICAL_KEY, "library_");
        config.set(TablePrefixResolver.LEGACY_KEY, "legacy_");

        TablePrefixResolver.Resolution resolution = PluginConfig.resolveTablePrefix(config);
        assertEquals("library_", resolution.prefix());
        assertFalse(resolution.usedLegacyKey());
        assertTrue(resolution.legacyKeyPresent());
    }

    @Test
    void jarDefaults_missingKeysUseDefaultPrefix() throws Exception {
        YamlConfiguration defaults = loadShippedDefaults();
        YamlConfiguration config = new YamlConfiguration();
        config.setDefaults(defaults);

        TablePrefixResolver.Resolution resolution = PluginConfig.resolveTablePrefix(config);
        assertEquals(TablePrefixResolver.DEFAULT_PREFIX, resolution.prefix());
        assertFalse(resolution.usedLegacyKey());
        assertFalse(resolution.legacyKeyPresent());
    }

    /**
     * Loads the packaged default {@code config.yml} the same way Paper does.
     *
     * @return the shipped defaults
     */
    private static YamlConfiguration loadShippedDefaults() throws Exception {
        try (InputStream input = DefaultConfigPrefixTest.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(input, "Default config.yml must be packaged with the plugin");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(input, StandardCharsets.UTF_8));
        }
    }
}
