package org.clockworx.bookcase.inventory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.stream.IntStream;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.database.DatabaseManager;
import org.clockworx.bookcase.entity.LocationKey;
import org.clockworx.bookcase.model.Bookcase;

/**
 * Manages the creation, tracking, and saving of custom bookcase inventories.
 */
public class InventoryManager {

    public static final int INVENTORY_SIZE = 27; // Standard single chest size
    public static final String INVENTORY_TITLE_PREFIX = "Bookcase @ ";

    private final BookcasePlugin plugin;
    private final DatabaseManager dbManager;
    // Tracks the Bukkit Inventory object mapped to its corresponding LocationKey
    // Useful for identifying bookcase inventories in events
    private final Map<Inventory, LocationKey> openInventories = new HashMap<>();
    // Optional: Track which player opened which inventory (if needed for complex logic)
    // private final Map<UUID, Inventory> playerOpenInventory = new HashMap<>();
    private final Map<Inventory, Boolean> readOnlyInventories = new HashMap<>(); // Track read-only status

    public InventoryManager(BookcasePlugin plugin) {
        this.plugin = plugin;
        this.dbManager = plugin.getDatabaseManager();
    }

    /**
     * Creates the title string for a bookcase inventory based on its location.
     *
     * @param location The location of the bookcase.
     * @return The formatted inventory title.
     */
    public static String createInventoryTitle(Location location) {
        return INVENTORY_TITLE_PREFIX + location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ();
    }

    /**
     * Opens a bookcase inventory for a player.
     * Loads items from the provided Bookcase object.
     *
     * @param player   The player opening the inventory.
     * @param bookcase The bookcase data (including items).
     * @param readOnly If true, the inventory should prevent modifications.
     */
    public void openBookcaseInventory(Player player, Bookcase bookcase, boolean readOnly) {
        if (bookcase == null || bookcase.getLocation() == null) {
            plugin.getLogger().warning("Attempted to open inventory for null bookcase or location.");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, INVENTORY_SIZE, createInventoryTitle(bookcase.getLocation()));

        // Populate inventory with items from the bookcase model
        if (bookcase.getItems() != null) {
            for (int i = 0; i < Math.min(bookcase.getItems().size(), INVENTORY_SIZE); i++) {
                ItemStack item = bookcase.getItems().get(i);
                if (item != null) {
                    inv.setItem(i, item);
                }
            }
        }

        LocationKey key = new LocationKey(bookcase.getLocation());
        openInventories.put(inv, key); // Track this inventory
        // playerOpenInventory.put(player.getUniqueId(), inv); // Optional tracking
        if (readOnly) {
            readOnlyInventories.put(inv, true);
        }

        player.openInventory(inv);
        plugin.getLogger().info("Opened " + (readOnly ? "read-only " : "") + "inventory for bookcase at " + key + " for player " + player.getName());
    }

    /**
     * Saves the contents of a closing bookcase inventory to the database.
     *
     * @param inventory The Bukkit Inventory that was closed.
     */
    public void saveInventory(Inventory inventory) {
        LocationKey locationKey = openInventories.remove(inventory); // Remove from tracking
        readOnlyInventories.remove(inventory); // Remove read-only tracking too
        if (locationKey == null) {
            // This inventory wasn't tracked, likely not a bookcase inventory we manage
            return;
        }

        plugin.getLogger().info("Saving inventory for bookcase at " + locationKey);

        // Clear existing items for this bookcase first
        // This is simpler than tracking individual changes but might be less performant for huge databases
        // An alternative is fetching the existing Bookcase, updating its item list, and saving.
        
        // Since BookcaseEntity uses CascadeType.ALL and orphanRemoval=true, 
        // simply fetching the entity, clearing its items list, adding new items,
        // and merging should handle deletes and adds/updates correctly.

        dbManager.getBookcaseByLocation(locationKey.toLocation()).thenComposeAsync(bookcaseOpt -> {
            if (bookcaseOpt == null) {
                 plugin.getLogger().warning("Cannot save inventory, bookcase at " + locationKey + " not found in DB.");
                 // Don't throw here, might be expected if block broken simultaneously?
                 return CompletableFuture.completedFuture(null);
            }
            
            Bookcase bookcase = bookcaseOpt; // Assume it exists
            
            // Update the item list in the domain object
            List<ItemStack> currentItems = IntStream.range(0, INVENTORY_SIZE)
                    .mapToObj(inventory::getItem)
                    .toList(); // Get snapshot of items
            bookcase.setItems(currentItems);
            
            // Save the updated bookcase object (which cascades item updates/inserts/deletes)
            return dbManager.saveBookcase(bookcase);
            
        }).exceptionally(ex -> {
            plugin.getLogger().log(Level.SEVERE, "Failed to save bookcase inventory contents for " + locationKey, ex);
            // Notify relevant player? Maybe not feasible if player logged off.
            return null;
        });

        // Optional: Remove player tracking
        // playerOpenInventory.entrySet().removeIf(entry -> entry.getValue().equals(inventory));
    }

    /**
     * Checks if a given inventory is a bookcase inventory managed by this manager.
     *
     * @param inventory The inventory to check.
     * @return True if it is a tracked bookcase inventory, false otherwise.
     */
    public boolean isBookcaseInventory(Inventory inventory) {
        return openInventories.containsKey(inventory);
        // A more robust check might involve checking the inventory title format
        // return inventory.getHolder() == null && inventory.getTitle().startsWith(INVENTORY_TITLE_PREFIX);
    }

    /**
     * Gets the LocationKey associated with an open bookcase inventory.
     *
     * @param inventory The bookcase inventory.
     * @return The LocationKey, or null if the inventory is not tracked.
     */
    public LocationKey getLocationKeyForInventory(Inventory inventory) {
        return openInventories.get(inventory);
    }
    
    /**
     * Checks if a tracked inventory was opened in read-only mode.
     *
     * @param inventory The inventory to check.
     * @return True if the inventory is tracked and marked as read-only, false otherwise.
     */
    public boolean isReadOnly(Inventory inventory) {
        return readOnlyInventories.getOrDefault(inventory, false);
    }

    /**
     * Checks if an inventory corresponding to the given LocationKey is currently open.
     *
     * @param locationKey The LocationKey to check.
     * @return True if an inventory for this location is tracked as open, false otherwise.
     */
    public boolean isInventoryOpen(LocationKey locationKey) {
        // Check if any value in the openInventories map matches the given key
        return openInventories.containsValue(locationKey);
    }

    /**
     * Called when the plugin disables to clear tracking.
     */
    public void clear() {
        openInventories.clear();
        readOnlyInventories.clear();
        // playerOpenInventory.clear();
        plugin.getLogger().info("Cleared InventoryManager tracking.");
    }
} 