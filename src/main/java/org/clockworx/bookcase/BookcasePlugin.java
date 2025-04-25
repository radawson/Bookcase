package org.clockworx.bookcase;

import org.bukkit.plugin.java.JavaPlugin;
import org.clockworx.bookcase.config.PluginConfig;
import org.clockworx.bookcase.database.DatabaseInitializer;
import org.clockworx.bookcase.database.DatabaseManager;
import org.clockworx.bookcase.database.HibernateConfig;
import org.clockworx.bookcase.database.HibernateDatabaseManager;
import org.flywaydb.core.api.FlywayException;
import org.clockworx.bookcase.inventory.InventoryManager;
import org.clockworx.bookcase.listener.BookcaseListener;
import org.clockworx.bookcase.command.BookcaseCommandExecutor;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Main class for the Bookcase plugin.
 * Allows players to store readable items in bookcases.
 */
public class BookcasePlugin extends JavaPlugin {

    private static final Logger LOGGER = Logger.getLogger("Bookcase");
    private PluginConfig pluginConfig;
    private DatabaseManager databaseManager;
    private DatabaseInitializer databaseInitializer;
    private InventoryManager inventoryManager;

    @Override
    public void onEnable() {
        LOGGER.info("Enabling Bookcase plugin v" + getDescription().getVersion() + "...");

        // 1. Load configuration
        try {
            this.pluginConfig = new PluginConfig(this);
            this.pluginConfig.load();
            LOGGER.info("Configuration loaded.");
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to load configuration! Disabling plugin.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 2. Initialize Database Schema (Flyway)
        try {
            this.databaseInitializer = new DatabaseInitializer(this, pluginConfig);
            this.databaseInitializer.initialize();
            LOGGER.info("Database schema initialized/migrated successfully.");
        } catch (FlywayException e) {
            LOGGER.log(Level.SEVERE, "Database migration failed! Check configuration and database status. Disabling plugin.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "An unexpected error occurred during database initialization. Disabling plugin.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 3. Initialize Database Manager (Hibernate)
        try {
            // HibernateConfig initializes SessionFactory lazily, but we can trigger it here
            // The constructor will pass 'this' to HibernateConfig for lazy init if needed
            this.databaseManager = new HibernateDatabaseManager(this);
            // Explicitly call initialize which now confirms SessionFactory is ready
            this.databaseManager.initialize().join(); // Wait for completion
            LOGGER.info("DatabaseManager initialized successfully.");
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to initialize Hibernate/DatabaseManager! Disabling plugin.", e);
            // Attempt to clean up Hibernate SessionFactory if it was partially initialized
            HibernateConfig.shutdown();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 4. Initialize Inventory Manager (Depends on DatabaseManager)
        try {
            this.inventoryManager = new InventoryManager(this);
            LOGGER.info("InventoryManager initialized.");
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to initialize InventoryManager! Disabling plugin.", e);
            HibernateConfig.shutdown(); // Clean up previous step
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 5. Register Event Listeners (Depends on InventoryManager, etc.)
        getServer().getPluginManager().registerEvents(new BookcaseListener(this), this);
        LOGGER.info("Event listeners registered.");
        
        // 6. Register Commands
        getCommand("bookcase").setExecutor(new BookcaseCommandExecutor(this));
        LOGGER.info("Commands registered.");

        LOGGER.info("Bookcase plugin v" + getDescription().getVersion() + " enabled successfully.");
    }

    @Override
    public void onDisable() {
        LOGGER.info("Disabling Bookcase plugin...");

        // Shutdown DatabaseManager (if initialized)
        if (databaseManager != null) {
            try {
                // Currently a no-op, but good practice to call
                databaseManager.shutdown().join(); // Wait for completion
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error during DatabaseManager shutdown", e);
            }
        }

        // Shutdown Hibernate SessionFactory (this is the important one)
        HibernateConfig.shutdown();
        LOGGER.info("Database connections closed.");

        LOGGER.info("Bookcase plugin disabled.");
    }

    /**
     * Gets the loaded plugin configuration.
     *
     * @return The PluginConfig instance.
     */
    public PluginConfig getPluginConfig() {
        return pluginConfig;
    }

    /**
     * Gets the active DatabaseManager instance.
     *
     * @return The DatabaseManager instance.
     * @throws IllegalStateException if the plugin is not enabled or DB init failed.
     */
    public DatabaseManager getDatabaseManager() {
        if (databaseManager == null) {
            throw new IllegalStateException("DatabaseManager is not available. Plugin might be disabled or failed to initialize.");
        }
        return databaseManager;
    }

    /**
     * Gets the active InventoryManager instance.
     *
     * @return The InventoryManager instance.
     * @throws IllegalStateException if the plugin is not enabled or init failed.
     */
    public InventoryManager getInventoryManager() {
        if (inventoryManager == null) {
            // This shouldn't happen if onEnable completed successfully
            throw new IllegalStateException("InventoryManager is not available. Plugin might be disabled or failed to initialize.");
        }
        return inventoryManager;
    }
} 