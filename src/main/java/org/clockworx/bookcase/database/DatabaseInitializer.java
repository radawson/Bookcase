package org.clockworx.bookcase.database;

import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.config.PluginConfig;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.configuration.FluentConfiguration;

import java.io.File;
import java.util.logging.Level;

/**
 * Handles database schema initialization and migration using Flyway.
 * Configures Flyway based on the database type specified in the plugin configuration.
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
     * @throws FlywayException if migrations fail.
     */
    public void initialize() throws FlywayException {
        String dbType = config.getDatabaseType();
        plugin.getLogger().log(Level.INFO, "Initializing database schema using Flyway for type: " + dbType + "...");

        FluentConfiguration flywayConfig = Flyway.configure(plugin.getClass().getClassLoader())
            .loggers("slf4j") // Use SLF4J integration provided by Paper/Logback
            ;

        String location = "db/migration/common"; // Use common location for compatible SQL
        String url;
        String user = null;
        String password = null;

        if ("mysql".equalsIgnoreCase(dbType)) {
            // location = "db/migration/mysql"; // Keep if MySQL needs specific scripts later
            url = String.format("jdbc:mysql://%s:%d/%s?useSSL=false&autoReconnect=true",
                    config.getMysqlHost(),
                    config.getMysqlPort(),
                    config.getMysqlDatabase());
            user = config.getMysqlUsername();
            password = config.getMysqlPassword();
             // Add MySQL specific properties if needed

        } else if ("sqlite".equalsIgnoreCase(dbType)) {
            // location = "db/migration/sqlite"; // Keep if SQLite needs specific scripts later
            File dbFile = new File(plugin.getDataFolder(), config.getSqliteFile());
            dbFile.getParentFile().mkdirs(); // Ensure data folder exists
            url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
            // SQLite doesn't typically require user/password

        } else {
            plugin.getLogger().log(Level.SEVERE, "Unsupported database type configured for Flyway: '" + dbType + "'");
            throw new FlywayException("Unsupported database type for Flyway: " + dbType);
        }

        flywayConfig
            .locations(location) // Path to migration scripts within the JAR
            .dataSource(url, user, password)
            // Use baseline for existing shared schemas: create history table marked as V0,
            // then proceed to run V1+ migrations normally.
            .baselineOnMigrate(true)
            .baselineVersion("0")
            .table(config.getTablePrefix() + "flyway_schema_history"); // Use prefix from config

        try {
            Flyway flyway = flywayConfig.load();
            flyway.migrate();
            plugin.getLogger().log(Level.INFO, "Flyway migration completed successfully for " + dbType + ".");
        } catch (FlywayException e) {
            plugin.getLogger().log(Level.SEVERE, "Flyway migration failed for " + dbType + ": " + e.getMessage(), e);
            throw e; // Re-throw to potentially halt plugin enable
        }
    }
} 