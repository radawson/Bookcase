package org.clockworx.bookcase.database;

import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.config.PluginConfig;
// TODO: Import Bookcase entity classes once created
// import org.clockworx.bookcase.entity.BookcaseEntity;
// import org.clockworx.bookcase.entity.BookcaseItemEntity;
import org.clockworx.bookcase.entity.BookcaseEntity;
import org.clockworx.bookcase.entity.BookcaseItemEntity;
import org.clockworx.bookcase.entity.LocationKey; // Not strictly needed but good practice

import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.hibernate.cfg.Environment;
import org.hibernate.hikaricp.internal.HikariCPConnectionProvider;

import java.io.File;
import java.util.Properties;
import java.util.logging.Level;

/**
 * Configures and initializes Hibernate ORM for the Bookcase plugin.
 * Handles MySQL and SQLite connections using HikariCP (for MySQL) and applies naming strategies.
 * SessionFactory is initialized lazily on first request.
 */
public class HibernateConfig {
    private static volatile SessionFactory sessionFactory; // volatile for thread safety
    private static volatile boolean initialized = false; // volatile for thread safety
    private static final Object initLock = new Object(); // Lock object for synchronization

    /**
     * Initializes Hibernate based on the provided plugin configuration.
     * This method is synchronized and uses double-checked locking for thread safety.
     *
     * @param plugin The BookcasePlugin instance (for logging and accessing data folder).
     * @param config The loaded PluginConfig containing database settings.
     */
    private static void initializeInternal(BookcasePlugin plugin, PluginConfig config) {
        // Double-checked locking pattern
        if (initialized) {
            return;
        }
        synchronized (initLock) {
            if (initialized) {
                return; // Check again inside synchronized block
            }

            try {
                plugin.getLogger().log(Level.INFO, "Initializing Hibernate SessionFactory for Bookcase...");

                // Get database configuration from PluginConfig
                String dbType = config.getDatabaseType();
                String tablePrefix = config.getTablePrefix(); // Get prefix from config

                // Configure Hibernate
                Configuration configuration = new Configuration();
                Properties settings = new Properties();

                // Common settings
                // settings.put(Environment.SHOW_SQL, config.isDebugEnabled()); // Add debug setting to PluginConfig if needed
                settings.put(Environment.SHOW_SQL, "false"); // Default to false
                settings.put(Environment.HBM2DDL_AUTO, "validate"); // Validate schema (Flyway handles creation/migration)
                settings.put(Environment.CURRENT_SESSION_CONTEXT_CLASS, "thread");

                // Apply Table Prefix using custom strategy
                settings.put(Environment.PHYSICAL_NAMING_STRATEGY, new PrefixPhysicalNamingStrategy(tablePrefix));
                plugin.getLogger().log(Level.INFO, "Applying Hibernate table prefix: '" + tablePrefix + "'");

                // Database-specific settings
                if ("mysql".equalsIgnoreCase(dbType)) {
                    plugin.getLogger().log(Level.INFO, "Configuring Hibernate for MySQL...");
                    settings.put(Environment.DIALECT, "org.hibernate.dialect.MySQLDialect");
                    settings.put(Environment.CONNECTION_PROVIDER, HikariCPConnectionProvider.class.getName()); // Use class name string

                    // Hikari Specific Properties for MySQL
                    String jdbcUrl = String.format("jdbc:mysql://%s:%d/%s?useSSL=false&autoReconnect=true",
                        config.getMysqlHost(),
                        config.getMysqlPort(),
                        config.getMysqlDatabase());
                    settings.put("hibernate.hikari.jdbcUrl", jdbcUrl);
                    settings.put("hibernate.hikari.username", config.getMysqlUsername());
                    settings.put("hibernate.hikari.password", config.getMysqlPassword());
                    settings.put("hibernate.hikari.driverClassName", "com.mysql.cj.jdbc.Driver");
                    settings.put("hibernate.hikari.maximumPoolSize", String.valueOf(config.getPoolMaxSize()));
                    settings.put("hibernate.hikari.minimumIdle", String.valueOf(config.getPoolMinIdle()));
                    settings.put("hibernate.hikari.idleTimeout", String.valueOf(config.getPoolIdleTimeout()));
                    settings.put("hibernate.hikari.connectionTimeout", String.valueOf(config.getPoolConnectionTimeout()));
                    settings.put("hibernate.hikari.maxLifetime", String.valueOf(config.getPoolMaxLifetime()));
                    settings.put("hibernate.hikari.autoCommit", "true");
                    // Add any other necessary HikariCP properties here
                    settings.put("hibernate.hikari.poolName", "BookcaseHikariPool");

                } else if ("sqlite".equalsIgnoreCase(dbType)) {
                    plugin.getLogger().log(Level.INFO, "Configuring Hibernate for SQLite...");
                    // Ensure the directory exists for the SQLite file
                    File dbFile = new File(plugin.getDataFolder(), config.getSqliteFile());
                    dbFile.getParentFile().mkdirs(); // Create plugin data folder if needed

                    settings.put(Environment.DIALECT, "org.hibernate.community.dialect.SQLiteDialect");
                    settings.put(Environment.URL, "jdbc:sqlite:" + dbFile.getAbsolutePath());
                    settings.put(Environment.DRIVER, "org.sqlite.JDBC"); // Driver class for SQLite

                    // SQLite specific settings (No connection pool needed usually)
                    settings.put(Environment.POOL_SIZE, "1"); // Typically 1 for embedded SQLite
                    settings.put(Environment.AUTOCOMMIT, "true");
                    // Optional: settings.put(Environment.ISOLATION, "READ_UNCOMMITTED");

                } else {
                    plugin.getLogger().log(Level.SEVERE, "Unsupported database type configured for Hibernate: '" + dbType + "'");
                    throw new IllegalArgumentException("Unsupported database type: " + dbType);
                }

                configuration.setProperties(settings);

                // Add entity classes
                // TODO: Add BookcaseEntity and BookcaseItemEntity once created
                // configuration.addAnnotatedClass(BookcaseEntity.class);
                // configuration.addAnnotatedClass(BookcaseItemEntity.class);
                configuration.addAnnotatedClass(BookcaseEntity.class);
                configuration.addAnnotatedClass(BookcaseItemEntity.class);
                // LocationKey is discovered via @Embeddable in BookcaseEntity

                // Build session factory
                sessionFactory = configuration.buildSessionFactory();
                initialized = true; // Mark as initialized SUCCESSFULLY
                plugin.getLogger().log(Level.INFO, "Hibernate SessionFactory built successfully.");

            } catch (Throwable ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to initialize Hibernate SessionFactory: " + ex.getMessage(), ex);
                // Do not set initialized = true on failure
                throw new ExceptionInInitializerError(ex);
            }
        } // End synchronized block
    }

    /**
     * Gets the initialized SessionFactory instance.
     * Initializes the SessionFactory on the first call if it hasn't been already.
     *
     * @return The SessionFactory instance.
     * @throws IllegalStateException if the plugin instance or config isn't available or initialization fails.
     */
    public static SessionFactory getSessionFactory() {
        if (!initialized) {
            BookcasePlugin pluginInstance = BookcasePlugin.getPlugin(BookcasePlugin.class);
            if (pluginInstance == null) {
                 throw new IllegalStateException("Cannot initialize Hibernate: BookcasePlugin instance not available.");
            }
            PluginConfig configInstance = pluginInstance.getPluginConfig();
             if (configInstance == null) {
                 throw new IllegalStateException("Cannot initialize Hibernate: PluginConfig not available.");
            }
            // initializeInternal handles synchronization and initialization logic
            initializeInternal(pluginInstance, configInstance);
        }
        // After attempting initialization, check if successful
         if (sessionFactory == null) {
             // Initialization failed inside initializeInternal
             throw new IllegalStateException("Hibernate SessionFactory could not be initialized. Check previous logs for errors.");
         }
        return sessionFactory;
    }

    /**
     * Shuts down Hibernate by closing the SessionFactory if it exists and is open.
     * Resets the initialized state.
     */
    public static void shutdown() {
        synchronized (initLock) { // Synchronize shutdown as well
            if (sessionFactory != null && !sessionFactory.isClosed()) {
                BookcasePlugin pluginInstance = BookcasePlugin.getPlugin(BookcasePlugin.class);
                if (pluginInstance != null) { // Log only if plugin is still available
                     pluginInstance.getLogger().log(Level.INFO, "Shutting down Hibernate SessionFactory...");
                }
                try {
                    sessionFactory.close();
                } catch (Exception e) {
                     if (pluginInstance != null) {
                          pluginInstance.getLogger().log(Level.SEVERE, "Error closing Hibernate SessionFactory", e);
                     }
                }
            }
            // Reset state regardless of whether it was closed successfully
            sessionFactory = null;
            initialized = false;
        }
    }
} 