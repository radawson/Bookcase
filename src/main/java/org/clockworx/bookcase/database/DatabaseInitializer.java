package org.clockworx.bookcase.database;

import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.config.PluginConfig;
import org.clockworx.data.flyway.FlywayMigrator;
import org.flywaydb.core.api.FlywayException;

/**
 * Handles database schema initialization and migration using Flyway.
 * Delegates to the shared clockworx-data {@link FlywayMigrator}, which handles
 * classloader swapping, JDBC driver loading, baseline configuration, the
 * {@code ${tablePrefix}} placeholder, and the prefixed schema history table.
 * Bookcase keeps its migration scripts under {@code db/migration/common}
 * (SQL compatible with both SQLite and MySQL).
 */
public class DatabaseInitializer {

    private final BookcasePlugin plugin;
    private final PluginConfig config;

    public DatabaseInitializer(BookcasePlugin plugin, PluginConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    /**
     * Initializes the database by running Flyway migrations.
     *
     * <p>Existing databases that applied the original hardcoded V1 script keep
     * their tables. A targeted checksum repair updates only the known legacy V1
     * history checksum so placeholder-based validation succeeds. The configured
     * table prefix is applied through Flyway's {@code ${tablePrefix}} placeholder
     * and the prefixed schema history table.</p>
     *
     * @throws FlywayException if migrations fail.
     */
    public void initialize() throws FlywayException {
        ClassLoader classLoader = plugin.getClass().getClassLoader();
        LegacyFlywayChecksumRepair.repairIfNeeded(classLoader, config.getDatabaseSettings(), plugin.getLogger());
        FlywayMigrator.migrate(classLoader,
                config.getDatabaseSettings(), plugin.getLogger(),
                LegacyFlywayChecksumRepair.MIGRATION_LOCATION);
    }
}
