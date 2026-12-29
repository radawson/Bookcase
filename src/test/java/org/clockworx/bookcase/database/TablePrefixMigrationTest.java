package org.clockworx.bookcase.database;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ForkJoinPool;
import java.util.logging.Logger;

import org.clockworx.bookcase.entity.BookcaseEntity;
import org.clockworx.bookcase.entity.BookcaseItemEntity;
import org.clockworx.data.DatabaseSettings;
import org.clockworx.data.DatabaseType;
import org.clockworx.data.flyway.FlywayMigrator;
import org.clockworx.data.hibernate.HibernateSessionManager;
import org.flywaydb.core.Flyway;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies that the configured table prefix is applied to Flyway migrations,
 * Hibernate mappings, and queries on SQLite and MySQL.
 */
class TablePrefixMigrationTest {

    private static final Logger LOGGER = Logger.getLogger(TablePrefixMigrationTest.class.getName());

    @TempDir
    Path tempDir;

    @Test
    void currentAndLegacyScripts_keepExpectedFlywayChecksums() {
        Flyway current = Flyway.configure(getClass().getClassLoader())
                .dataSource("jdbc:sqlite:" + tempDir.resolve("checksum-current.db").toAbsolutePath(), "", "")
                .locations(LegacyFlywayChecksumRepair.MIGRATION_LOCATION)
                .placeholders(Map.of("tablePrefix", "bookcase_"))
                .load();
        Flyway legacy = Flyway.configure(getClass().getClassLoader())
                .dataSource("jdbc:sqlite:" + tempDir.resolve("checksum-legacy.db").toAbsolutePath(), "", "")
                .locations("classpath:db/migration/legacy")
                .load();

        assertEquals(LegacyFlywayChecksumRepair.PLACEHOLDER_V1_CHECKSUM,
                current.info().pending()[0].getChecksum());
        assertEquals(LegacyFlywayChecksumRepair.LEGACY_V1_CHECKSUM,
                legacy.info().pending()[0].getChecksum());
    }

    @Test
    void sqlite_defaultPrefix_createsDefaultTablesAndValidatesHibernate() throws Exception {
        DatabaseSettings settings = sqliteSettings("default.db", "bookcase_");
        migrateCurrent(settings);
        assertPrefixedTables(settings, "bookcase_");
        assertHibernateCanQuery(settings, "bookcase_");
        assertEquals(LegacyFlywayChecksumRepair.PLACEHOLDER_V1_CHECKSUM, appliedV1Checksum(settings));
    }

    @Test
    void sqlite_customPrefix_createsCustomTablesAndValidatesHibernate() throws Exception {
        DatabaseSettings settings = sqliteSettings("custom.db", "library_");
        migrateCurrent(settings);
        assertPrefixedTables(settings, "library_");
        assertFalse(tableExists(settings, "bookcase_BookcaseEntity"));
        assertHibernateCanQuery(settings, "library_");
    }

    @Test
    void sqlite_legacyDefaultDatabase_repairsChecksumWithoutRenamingTables() throws Exception {
        DatabaseSettings settings = sqliteSettings("legacy.db", "bookcase_");
        applyLegacyMigration(settings);
        insertSampleRow(settings, "bookcase_");
        assertEquals(LegacyFlywayChecksumRepair.LEGACY_V1_CHECKSUM, appliedV1Checksum(settings));

        migrateCurrent(settings);

        assertEquals(LegacyFlywayChecksumRepair.PLACEHOLDER_V1_CHECKSUM, appliedV1Checksum(settings));
        assertPrefixedTables(settings, "bookcase_");
        assertEquals(1, countBookcases(settings, "bookcase_"));
        assertHibernateCanQuery(settings, "bookcase_");
    }

    @Test
    void sqlite_failedLegacyV1_isNotRepairedOrRerun() throws Exception {
        DatabaseSettings settings = sqliteSettings("failed-legacy.db", "bookcase_");
        applyLegacyMigration(settings);
        insertSampleRow(settings, "bookcase_");
        markV1Failed(settings);

        LegacyFlywayChecksumRepair.repairIfNeeded(
                TablePrefixMigrationTest.class.getClassLoader(), settings, LOGGER);

        assertEquals(LegacyFlywayChecksumRepair.LEGACY_V1_CHECKSUM, appliedV1Checksum(settings));
        assertFalse(appliedV1Succeeded(settings));
        assertPrefixedTables(settings, "bookcase_");
        assertEquals(1, countBookcases(settings, "bookcase_"));
    }

    @Test
    void mysql_defaultAndCustomPrefixes_createMatchingTables() throws Exception {
        requireMysql();

        String defaultDb = "bookcase_prefix_default";
        String customDb = "bookcase_prefix_custom";
        recreateMysqlDatabase(defaultDb);
        recreateMysqlDatabase(customDb);

        DatabaseSettings defaultSettings = mysqlSettings(defaultDb, "bookcase_");
        migrateCurrent(defaultSettings);
        assertPrefixedTables(defaultSettings, "bookcase_");
        assertHibernateCanQuery(defaultSettings, "bookcase_");

        DatabaseSettings customSettings = mysqlSettings(customDb, "library_");
        migrateCurrent(customSettings);
        assertPrefixedTables(customSettings, "library_");
        assertFalse(tableExists(customSettings, "bookcase_BookcaseEntity"));
        assertHibernateCanQuery(customSettings, "library_");
    }

    @Test
    void mysql_legacyDefaultDatabase_repairsChecksumWithoutRenamingTables() throws Exception {
        requireMysql();

        String database = "bookcase_prefix_legacy";
        recreateMysqlDatabase(database);
        DatabaseSettings settings = mysqlSettings(database, "bookcase_");
        applyLegacyMigration(settings);
        insertSampleRow(settings, "bookcase_");

        migrateCurrent(settings);

        assertEquals(LegacyFlywayChecksumRepair.PLACEHOLDER_V1_CHECKSUM, appliedV1Checksum(settings));
        assertPrefixedTables(settings, "bookcase_");
        assertEquals(1, countBookcases(settings, "bookcase_"));
        assertHibernateCanQuery(settings, "bookcase_");
    }

    @Test
    void mysql_failedLegacyV1_isNotRepairedOrRerun() throws Exception {
        requireMysql();

        String database = "bookcase_prefix_failed_legacy";
        recreateMysqlDatabase(database);
        DatabaseSettings settings = mysqlSettings(database, "bookcase_");
        applyLegacyMigration(settings);
        insertSampleRow(settings, "bookcase_");
        markV1Failed(settings);

        LegacyFlywayChecksumRepair.repairIfNeeded(
                TablePrefixMigrationTest.class.getClassLoader(), settings, LOGGER);

        assertEquals(LegacyFlywayChecksumRepair.LEGACY_V1_CHECKSUM, appliedV1Checksum(settings));
        assertFalse(appliedV1Succeeded(settings));
        assertPrefixedTables(settings, "bookcase_");
        assertEquals(1, countBookcases(settings, "bookcase_"));
    }

    /**
     * Runs the same repair-then-migrate sequence used at plugin startup.
     *
     * @param settings database settings for the test schema
     */
    private static void migrateCurrent(DatabaseSettings settings) {
        LegacyFlywayChecksumRepair.repairIfNeeded(
                TablePrefixMigrationTest.class.getClassLoader(), settings, LOGGER);
        FlywayMigrator.migrate(
                TablePrefixMigrationTest.class.getClassLoader(),
                settings,
                LOGGER,
                LegacyFlywayChecksumRepair.MIGRATION_LOCATION);
    }

    /**
     * Applies the original hardcoded V1 script to simulate an existing default-prefix database.
     *
     * @param settings database settings for the test schema
     */
    private static void applyLegacyMigration(DatabaseSettings settings) {
        Flyway.configure(TablePrefixMigrationTest.class.getClassLoader())
                .dataSource(settings.url(), settings.user(), settings.password())
                .locations("classpath:db/migration/legacy")
                .table(settings.historyTableName())
                .load()
                .migrate();
    }

    private DatabaseSettings sqliteSettings(String fileName, String prefix) {
        Path dbFile = tempDir.resolve(fileName);
        return new DatabaseSettings(
                DatabaseType.SQLITE,
                "jdbc:sqlite:" + dbFile.toAbsolutePath(),
                "",
                "",
                prefix,
                1, 1, 1L, 1L, false, "validate");
    }

    private static DatabaseSettings mysqlSettings(String database, String prefix) {
        return new DatabaseSettings(
                DatabaseType.MYSQL,
                mysqlUrl(database),
                mysqlUser(),
                mysqlPassword(),
                prefix,
                2, 1, 30_000L, 10_000L, false, "validate");
    }

    private static void assertPrefixedTables(DatabaseSettings settings, String prefix) throws SQLException {
        Set<String> tables = listTables(settings);
        assertTrue(tables.contains(prefix + "BookcaseEntity"), tables.toString());
        assertTrue(tables.contains(prefix + "BookcaseItemEntity"), tables.toString());
        assertTrue(tables.contains(prefix + "flyway_schema_history"), tables.toString());
    }

    private static void assertHibernateCanQuery(DatabaseSettings settings, String prefix) throws SQLException {
        HibernateSessionManager sessions = new HibernateSessionManager(
                settings,
                List.of(BookcaseEntity.class, BookcaseItemEntity.class),
                ForkJoinPool.commonPool(),
                LOGGER);
        try (Session session = sessions.getSessionFactory().openSession()) {
            Long count = session.createQuery("select count(b) from BookcaseEntity b", Long.class)
                    .getSingleResult();
            assertTrue(count >= 0);
        } catch (RuntimeException e) {
            throw new AssertionError("Hibernate could not query prefix '" + prefix + "': " + rootCause(e), e);
        } finally {
            sessions.shutdown();
        }
        assertTrue(tableExists(settings, prefix + "BookcaseEntity"));
    }

    private static void insertSampleRow(DatabaseSettings settings, String prefix) throws SQLException {
        try (Connection connection = open(settings);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO " + prefix + "BookcaseEntity "
                             + "(world_uuid, x, y, z, owner_uuid, is_private) VALUES (?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setInt(2, 1);
            statement.setInt(3, 64);
            statement.setInt(4, 2);
            statement.setString(5, UUID.randomUUID().toString());
            statement.setBoolean(6, true);
            statement.executeUpdate();
        }
    }

    private static int countBookcases(DatabaseSettings settings, String prefix) throws SQLException {
        try (Connection connection = open(settings);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT COUNT(*) FROM " + prefix + "BookcaseEntity")) {
            assertTrue(resultSet.next());
            return resultSet.getInt(1);
        }
    }

    private static int appliedV1Checksum(DatabaseSettings settings) throws SQLException {
        try (Connection connection = open(settings);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT checksum FROM " + settings.historyTableName() + " WHERE version = ?")) {
            statement.setString(1, "1");
            try (ResultSet resultSet = statement.executeQuery()) {
                assertTrue(resultSet.next());
                return resultSet.getInt(1);
            }
        }
    }

    /**
     * Marks the applied V1 history row as failed without dropping existing tables.
     *
     * @param settings database settings for the test schema
     */
    private static void markV1Failed(DatabaseSettings settings) throws SQLException {
        try (Connection connection = open(settings);
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE " + settings.historyTableName() + " SET success = ? WHERE version = ?")) {
            statement.setBoolean(1, false);
            statement.setString(2, "1");
            assertEquals(1, statement.executeUpdate());
        }
    }

    /**
     * Returns whether the V1 history row is recorded as successful.
     *
     * @param settings database settings for the test schema
     * @return {@code true} when V1 succeeded
     */
    private static boolean appliedV1Succeeded(DatabaseSettings settings) throws SQLException {
        try (Connection connection = open(settings);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT success FROM " + settings.historyTableName() + " WHERE version = ?")) {
            statement.setString(1, "1");
            try (ResultSet resultSet = statement.executeQuery()) {
                assertTrue(resultSet.next());
                return resultSet.getBoolean(1);
            }
        }
    }

    private static boolean tableExists(DatabaseSettings settings, String tableName) throws SQLException {
        return listTables(settings).contains(tableName);
    }

    private static Set<String> listTables(DatabaseSettings settings) throws SQLException {
        Set<String> tables = new HashSet<>();
        try (Connection connection = open(settings);
             ResultSet resultSet = connection.getMetaData().getTables(
                     connection.getCatalog(), null, "%", new String[] {"TABLE"})) {
            while (resultSet.next()) {
                tables.add(resultSet.getString("TABLE_NAME"));
            }
        }
        return tables;
    }

    private static Connection open(DatabaseSettings settings) throws SQLException {
        return DriverManager.getConnection(settings.url(), settings.user(), settings.password());
    }

    /**
     * Skips MySQL tests locally when no server is listening, unless CI requires MySQL.
     */
    private static void requireMysql() {
        if (mysqlAvailable()) {
            return;
        }
        if ("true".equalsIgnoreCase(System.getenv("BOOKCASE_TEST_REQUIRE_MYSQL"))) {
            fail("MySQL is required for this test but is not available on localhost:3306");
        }
        assumeTrue(false, "MySQL is not available on localhost:3306");
    }

    private static boolean mysqlAvailable() {
        try (Connection ignored = DriverManager.getConnection(mysqlUrl("mysql"), mysqlUser(), mysqlPassword())) {
            return true;
        } catch (SQLException e) {
            try (Connection ignored = DriverManager.getConnection(
                    "jdbc:mysql://127.0.0.1:3306/?sslMode=DISABLED&allowPublicKeyRetrieval=true",
                    mysqlUser(), mysqlPassword())) {
                return true;
            } catch (SQLException ignoredToo) {
                return false;
            }
        }
    }

    private static void recreateMysqlDatabase(String database) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:3306/?sslMode=DISABLED&allowPublicKeyRetrieval=true",
                mysqlUser(), mysqlPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + database);
            statement.execute("CREATE DATABASE " + database);
        }
    }

    private static String mysqlUrl(String database) {
        return "jdbc:mysql://127.0.0.1:3306/" + database
                + "?sslMode=DISABLED&allowPublicKeyRetrieval=true";
    }

    private static String mysqlUser() {
        return System.getenv().getOrDefault("BOOKCASE_TEST_MYSQL_USER", "root");
    }

    private static String mysqlPassword() {
        return System.getenv().getOrDefault("BOOKCASE_TEST_MYSQL_PASSWORD", "");
    }

    private static String rootCause(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getClass().getName() + ": " + current.getMessage();
    }
}
