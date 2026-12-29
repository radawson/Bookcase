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
 * Confirms the shipped default config uses the canonical table-prefix key.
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
}
