package org.clockworx.bookcase.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.clockworx.data.DatabaseSettings;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.MigrationVersion;

/**
 * Keeps Flyway history valid after V1 switched from hardcoded {@code bookcase_}
 * table names to the {@code ${tablePrefix}} placeholder.
 *
 * <p>Flyway checksums versioned SQL migrations from the raw script text, before
 * placeholder replacement. Existing databases therefore store the checksum of
 * the original hardcoded V1 script ({@value #LEGACY_V1_CHECKSUM}). After the
 * placeholder change, that checksum no longer matches the script on disk
 * ({@value #PLACEHOLDER_V1_CHECKSUM}), even when the configured prefix is still
 * the default {@code bookcase_} and the applied SQL is identical.</p>
 *
 * <p>This repair runs only when a successful V1 history row still records the
 * known legacy checksum. It updates that row to the current script checksum and
 * leaves table names and data unchanged. Failed V1 rows are left in place so
 * Flyway can still report the original failure. Any other checksum mismatch is
 * left for Flyway validation to reject.</p>
 */
public final class LegacyFlywayChecksumRepair {

    /**
     * CRC32 checksum Flyway recorded for the original hardcoded V1 script
     * {@code V1__Create_initial_tables.sql}.
     */
    public static final int LEGACY_V1_CHECKSUM = 1152292247;

    /**
     * CRC32 checksum Flyway records for the placeholder V1 script. Versioned
     * migration checksums are independent of the configured prefix value.
     */
    public static final int PLACEHOLDER_V1_CHECKSUM = -1477544246;

    /** Classpath location of Bookcase migration scripts. */
    public static final String MIGRATION_LOCATION = "classpath:db/migration/common";

    private LegacyFlywayChecksumRepair() {
    }

    /**
     * Repairs the V1 history checksum when an existing database still records
     * the legacy hardcoded-script checksum on a successful migration.
     *
     * @param classLoader plugin classloader used to load migration scripts
     * @param settings    database connection settings, including the table prefix
     * @param logger      logger for repair diagnostics
     * @throws FlywayException if Flyway cannot inspect the history table or the
     *                         checksum update fails
     */
    public static void repairIfNeeded(ClassLoader classLoader, DatabaseSettings settings, Logger logger)
            throws FlywayException {
        ClassLoader originalClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(classLoader);
            loadDriver(classLoader, settings);

            Flyway flyway = flyway(classLoader, settings);
            MigrationInfo appliedV1 = findAppliedV1(flyway);
            if (!isSuccessfulLegacyV1(appliedV1)) {
                return;
            }

            logger.log(Level.INFO,
                    "Repairing Flyway checksum for V1 after table-prefix placeholder migration. "
                            + "Existing tables are left unchanged.");
            updateSuccessfulLegacyChecksum(settings);
        } finally {
            Thread.currentThread().setContextClassLoader(originalClassLoader);
        }
    }

    /**
     * Builds a Flyway instance that matches {@code FlywayMigrator} placeholder
     * and history-table settings so checksum repair inspects the same scripts.
     *
     * @param classLoader plugin classloader
     * @param settings    database connection settings
     * @return a configured Flyway instance
     */
    static Flyway flyway(ClassLoader classLoader, DatabaseSettings settings) {
        return Flyway.configure(classLoader)
                .dataSource(settings.url(), settings.user(), settings.password())
                .locations(MIGRATION_LOCATION)
                .encoding("UTF-8")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .placeholders(Map.of("tablePrefix", settings.tablePrefix()))
                .table(settings.historyTableName())
                .load();
    }

    /**
     * Finds the applied V1 migration in the schema history, if present.
     *
     * <p>{@code Flyway.info().applied()} includes failed migrations, so callers
     * must still inspect {@link MigrationInfo#getState()}.</p>
     *
     * @param flyway the configured Flyway instance
     * @return the applied V1 info, or {@code null} when V1 has not been applied
     */
    private static MigrationInfo findAppliedV1(Flyway flyway) {
        MigrationVersion v1 = MigrationVersion.fromVersion("1");
        for (MigrationInfo info : flyway.info().applied()) {
            if (v1.equals(info.getVersion())) {
                return info;
            }
        }
        return null;
    }

    /**
     * Returns whether V1 succeeded with the known legacy checksum.
     *
     * <p>A checksum mismatch can leave a successful row in {@link MigrationState#SUCCESS}
     * or {@link MigrationState#OUTDATED}. Failed rows are excluded so repair cannot
     * drop the original failure record or rerun V1 against tables that already exist.</p>
     *
     * @param appliedV1 the applied V1 info, or {@code null}
     * @return {@code true} when the successful legacy checksum should be updated
     */
    private static boolean isSuccessfulLegacyV1(MigrationInfo appliedV1) {
        if (appliedV1 == null || appliedV1.getChecksum() == null) {
            return false;
        }
        MigrationState state = appliedV1.getState();
        if (state == null || !state.isApplied() || state.isFailed()) {
            return false;
        }
        return appliedV1.getChecksum() == LEGACY_V1_CHECKSUM;
    }

    /**
     * Updates the successful V1 history checksum from the legacy value to the
     * current placeholder-script checksum.
     *
     * @param settings database connection settings
     * @throws FlywayException if the history row cannot be updated
     */
    private static void updateSuccessfulLegacyChecksum(DatabaseSettings settings) throws FlywayException {
        String sql = "UPDATE " + settings.historyTableName()
                + " SET checksum = ? WHERE version = ? AND checksum = ? AND success = ?";
        try (Connection connection = DriverManager.getConnection(
                settings.url(), settings.user(), settings.password());
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, PLACEHOLDER_V1_CHECKSUM);
            statement.setString(2, "1");
            statement.setInt(3, LEGACY_V1_CHECKSUM);
            statement.setBoolean(4, true);
            int updated = statement.executeUpdate();
            if (updated != 1) {
                throw new FlywayException(
                        "Expected to repair one successful V1 history row, updated " + updated);
            }
        } catch (SQLException e) {
            throw new FlywayException("Failed to repair the legacy V1 Flyway checksum", e);
        }
    }

    /**
     * Loads the JDBC driver through the plugin classloader, matching FlywayMigrator.
     *
     * @param classLoader plugin classloader
     * @param settings    database connection settings
     * @throws FlywayException if the driver class is missing
     */
    private static void loadDriver(ClassLoader classLoader, DatabaseSettings settings) throws FlywayException {
        try {
            Class.forName(settings.type().getDriverClassName(), true, classLoader);
        } catch (ClassNotFoundException e) {
            throw new FlywayException(
                    "Could not find JDBC driver for database type: " + settings.type(), e);
        }
    }
}
