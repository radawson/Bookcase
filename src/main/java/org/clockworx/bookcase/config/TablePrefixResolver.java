package org.clockworx.bookcase.config;

/**
 * Resolves the database table prefix from plugin configuration.
 *
 * <p>The canonical key is {@code database.table-prefix}. The legacy key
 * {@code database.prefix} is accepted as a fallback alias so existing
 * configuration files keep working. Empty or missing values fall back to
 * {@link #DEFAULT_PREFIX}.</p>
 */
public final class TablePrefixResolver {

    /** Default prefix applied to Bookcase tables and the Flyway history table. */
    public static final String DEFAULT_PREFIX = "bookcase_";

    /** Canonical configuration key for the table prefix. */
    public static final String CANONICAL_KEY = "database.table-prefix";

    /** Legacy configuration key accepted as a fallback alias. */
    public static final String LEGACY_KEY = "database.prefix";

    private TablePrefixResolver() {
    }

    /**
     * Result of resolving the configured table prefix.
     *
     * @param prefix         the prefix to apply to table names
     * @param usedLegacyKey  {@code true} when the value came from {@link #LEGACY_KEY}
     * @param legacyKeyPresent {@code true} when {@link #LEGACY_KEY} is present in config
     */
    public record Resolution(String prefix, boolean usedLegacyKey, boolean legacyKeyPresent) {
    }

    /**
     * Resolves the table prefix from the canonical and legacy configuration values.
     *
     * <p>Resolution order:</p>
     * <ol>
     *   <li>Use {@code canonicalValue} when {@code canonicalKeyPresent} is {@code true}
     *       and the value is non-blank after trimming</li>
     *   <li>Otherwise use {@code legacyValue} when {@code legacyKeyPresent} is {@code true}
     *       and the value is non-blank after trimming</li>
     *   <li>Otherwise use {@link #DEFAULT_PREFIX}</li>
     * </ol>
     *
     * <p>When the canonical key is present, it wins even if the legacy key is also
     * present. A blank canonical value falls through to the legacy key, then to the
     * default.</p>
     *
     * @param canonicalKeyPresent whether {@link #CANONICAL_KEY} exists in the config
     * @param canonicalValue      raw canonical value, may be {@code null}
     * @param legacyKeyPresent    whether {@link #LEGACY_KEY} exists in the config
     * @param legacyValue         raw legacy value, may be {@code null}
     * @return the resolved prefix and whether the legacy key supplied it
     */
    public static Resolution resolve(boolean canonicalKeyPresent, String canonicalValue,
                                     boolean legacyKeyPresent, String legacyValue) {
        String canonical = normalize(canonicalValue);
        if (canonicalKeyPresent && canonical != null) {
            return new Resolution(canonical, false, legacyKeyPresent);
        }

        String legacy = normalize(legacyValue);
        if (legacyKeyPresent && legacy != null) {
            return new Resolution(legacy, true, true);
        }

        return new Resolution(DEFAULT_PREFIX, false, legacyKeyPresent);
    }

    /**
     * Trims a configured prefix and treats blank values as absent.
     *
     * @param value the raw configuration value
     * @return the trimmed prefix, or {@code null} when missing or blank
     */
    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
