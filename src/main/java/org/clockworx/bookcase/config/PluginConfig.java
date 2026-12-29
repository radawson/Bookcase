package org.clockworx.bookcase.config;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.clockworx.bookcase.BookcasePlugin;

import lombok.Getter;

/**
 * Handles loading and accessing plugin configuration values from config.yml.
 */
public class PluginConfig {

    private final BookcasePlugin plugin;
    private String databaseType;
    private String mysqlHost;
    private int mysqlPort;
    private String mysqlDatabase;
    private String mysqlUsername;
    private String mysqlPassword;
    private int poolMaxSize;
    private int poolMinIdle;
    private long poolConnectionTimeout;
    private long poolIdleTimeout;
    private long poolMaxLifetime;
    private String sqliteFile;
    private Set<Material> allowedItems;
    @Getter
    private String tablePrefix;

    public PluginConfig(BookcasePlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Loads the configuration from the plugin's config.yml file.
     * Sets default values if the file or specific settings are missing.
     */
    public void load() {
        plugin.saveDefaultConfig(); // Create config.yml if it doesn't exist
        FileConfiguration config = plugin.getConfig();

        // Load database settings
        databaseType = config.getString("database.type", "sqlite").toLowerCase();

        // Load MySQL specific settings
        ConfigurationSection mysqlSection = config.getConfigurationSection("database.mysql");
        if (mysqlSection != null) {
            mysqlHost = mysqlSection.getString("host", "localhost");
            mysqlPort = mysqlSection.getInt("port", 3306);
            mysqlDatabase = mysqlSection.getString("database", "bookcase");
            mysqlUsername = mysqlSection.getString("username", "user");
            mysqlPassword = mysqlSection.getString("password", "password");

            ConfigurationSection poolSettings = mysqlSection.getConfigurationSection("pool-settings");
            if (poolSettings != null) {
                poolMaxSize = poolSettings.getInt("maximum-pool-size", 10);
                poolMinIdle = poolSettings.getInt("minimum-idle", 5);
                poolConnectionTimeout = poolSettings.getLong("connection-timeout", 30000L);
                poolIdleTimeout = poolSettings.getLong("idle-timeout", 600000L);
                poolMaxLifetime = poolSettings.getLong("max-lifetime", 1800000L);
            } else {
                plugin.getLogger().warning("MySQL pool-settings section missing in config.yml. Using defaults.");
                // Set defaults explicitly if section is missing
                poolMaxSize = 10;
                poolMinIdle = 5;
                poolConnectionTimeout = 30000L;
                poolIdleTimeout = 600000L;
                poolMaxLifetime = 1800000L;
            }
        } else if (databaseType.equals("mysql")) {
            plugin.getLogger().warning("Database type is set to mysql, but database.mysql section is missing in config.yml. Using defaults.");
            // Set defaults if type is mysql but section is missing
            mysqlHost = "localhost";
            mysqlPort = 3306;
            mysqlDatabase = "bookcase";
            mysqlUsername = "user";
            mysqlPassword = "password";
            poolMaxSize = 10;
            poolMinIdle = 5;
            poolConnectionTimeout = 30000L;
            poolIdleTimeout = 600000L;
            poolMaxLifetime = 1800000L;
        }

        // Load SQLite specific settings
        ConfigurationSection sqliteSection = config.getConfigurationSection("database.sqlite");
        if (sqliteSection != null) {
            sqliteFile = sqliteSection.getString("file", "bookcase.db");
        } else if (databaseType.equals("sqlite")) {
            plugin.getLogger().warning("Database type is set to sqlite, but database.sqlite section is missing in config.yml. Using default file name 'bookcase.db'.");
            sqliteFile = "bookcase.db";
        }

        // Load allowed items
        allowedItems = new HashSet<>();
        List<String> itemNames = config.getStringList("bookcase.allowed-items");
        for (String itemName : itemNames) {
            try {
                Material material = Material.matchMaterial(itemName.toUpperCase());
                if (material != null) {
                    allowedItems.add(material);
                } else {
                    plugin.getLogger().warning("Invalid material name in allowed-items list: " + itemName);
                }
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Invalid material name in allowed-items list: " + itemName);
            }
        }

        if (allowedItems.isEmpty()) {
            plugin.getLogger().warning("No valid items found in bookcase.allowed-items list. Bookcases will not accept any items by default.");
        }

        // Canonical key is database.table-prefix. Existing configs that still use
        // the legacy database.prefix alias continue to work, with a warning.
        TablePrefixResolver.Resolution prefixResolution = resolveTablePrefix(config);
        this.tablePrefix = prefixResolution.prefix();
        if (prefixResolution.legacyKeyPresent()) {
            if (prefixResolution.usedLegacyKey()) {
                plugin.getLogger().warning("Config key '" + TablePrefixResolver.LEGACY_KEY
                        + "' is deprecated; rename it to '" + TablePrefixResolver.CANONICAL_KEY
                        + "'. The legacy value '" + this.tablePrefix + "' will continue to be used.");
            } else {
                plugin.getLogger().warning("Config key '" + TablePrefixResolver.LEGACY_KEY
                        + "' is deprecated and ignored because '" + TablePrefixResolver.CANONICAL_KEY
                        + "' is set. Remove '" + TablePrefixResolver.LEGACY_KEY + "' from config.yml.");
            }
        }
    }

    /**
     * Resolves the table prefix from a loaded configuration.
     *
     * <p>Paper registers the packaged {@code config.yml} as configuration
     * defaults. {@link FileConfiguration#contains(String)} therefore reports
     * {@code database.table-prefix} as present even when the on-disk file only
     * sets the legacy {@code database.prefix} key. Presence is checked with
     * {@code contains(path, true)} so those existing files keep their legacy
     * prefix. Values are read only when the key is actually set in the file.</p>
     *
     * @param config the loaded plugin configuration, including jar defaults
     * @return the resolved prefix and whether the legacy key supplied it
     */
    static TablePrefixResolver.Resolution resolveTablePrefix(FileConfiguration config) {
        boolean canonicalPresent = config.contains(TablePrefixResolver.CANONICAL_KEY, true);
        boolean legacyPresent = config.contains(TablePrefixResolver.LEGACY_KEY, true);
        return TablePrefixResolver.resolve(
                canonicalPresent,
                canonicalPresent ? config.getString(TablePrefixResolver.CANONICAL_KEY) : null,
                legacyPresent,
                legacyPresent ? config.getString(TablePrefixResolver.LEGACY_KEY) : null);
    }

    // --- Getters ---

    public String getDatabaseType() {
        return databaseType;
    }

    public String getMysqlHost() {
        return mysqlHost;
    }

    public int getMysqlPort() {
        return mysqlPort;
    }

    public String getMysqlDatabase() {
        return mysqlDatabase;
    }

    public String getMysqlUsername() {
        return mysqlUsername;
    }

    public String getMysqlPassword() {
        return mysqlPassword;
    }

    public int getPoolMaxSize() {
        return poolMaxSize;
    }

    public int getPoolMinIdle() {
        return poolMinIdle;
    }

    public long getPoolConnectionTimeout() {
        return poolConnectionTimeout;
    }

    public long getPoolIdleTimeout() {
        return poolIdleTimeout;
    }

    public long getPoolMaxLifetime() {
        return poolMaxLifetime;
    }

    public String getSqliteFile() {
        return sqliteFile;
    }

    public Set<Material> getAllowedItems() {
        // Return an immutable copy to prevent external modification
        return Set.copyOf(allowedItems);
    }

    /**
     * Builds the shared-library connection settings from this configuration.
     * Used by both Flyway migrations and the Hibernate session manager.
     * Constructs the JDBC URL from the type-specific config sections
     * (database.mysql.* or database.sqlite.file relative to the data folder).
     * The resolved {@code database.table-prefix} is passed through so Flyway
     * placeholders, the schema history table, and Hibernate table names all
     * share the same prefix.
     *
     * @return the database settings for the clockworx-data layer
     */
    public org.clockworx.data.DatabaseSettings getDatabaseSettings() {
        org.clockworx.data.DatabaseType type = org.clockworx.data.DatabaseType.fromString(databaseType);
        String url;
        String user = "";
        String password = "";
        if (type == org.clockworx.data.DatabaseType.MYSQL) {
            url = String.format("jdbc:mysql://%s:%d/%s?useSSL=false&autoReconnect=true",
                    mysqlHost, mysqlPort, mysqlDatabase);
            user = mysqlUsername;
            password = mysqlPassword;
        } else {
            java.io.File dbFile = new java.io.File(plugin.getDataFolder(), sqliteFile);
            dbFile.getParentFile().mkdirs(); // Ensure data folder exists
            url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        }
        // Flyway owns schema creation; Hibernate validates it against the entities.
        return new org.clockworx.data.DatabaseSettings(type, url, user, password, tablePrefix,
                poolMaxSize, poolMinIdle, poolIdleTimeout, poolConnectionTimeout, false, "validate");
    }
} 