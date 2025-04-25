package org.clockworx.bookcase.database;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.clockworx.bookcase.model.Bookcase;
import org.clockworx.bookcase.entity.LocationKey;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Interface for database operations related to bookcases.
 * Defines the contract for storing, retrieving, and managing bookcase data.
 */
public interface DatabaseManager {

    /**
     * Initializes the database connection and ensures the schema is up-to-date.
     * This is typically where migrations (like Flyway) would be run.
     *
     * @return A CompletableFuture that completes when initialization is finished, possibly exceptionally.
     */
    CompletableFuture<Void> initialize();

    /**
     * Shuts down the database connection pool and releases resources.
     *
     * @return A CompletableFuture that completes when shutdown is finished.
     */
    CompletableFuture<Void> shutdown();

    /**
     * Finds a bookcase by its location.
     *
     * @param location The Location of the bookcase block.
     * @return A CompletableFuture containing the Bookcase object, or null if not found.
     */
    CompletableFuture<Bookcase> getBookcaseByLocation(Location location);

    /**
     * Saves a bookcase's data (owner, privacy status, potentially items) to the database.
     * This performs an insert or update (upsert).
     *
     * @param bookcase The Bookcase object to save.
     * @return A CompletableFuture that completes when the save operation is finished.
     */
    CompletableFuture<Void> saveBookcase(Bookcase bookcase);

    /**
     * Deletes a bookcase and its associated items from the database, typically by location.
     *
     * @param location The Location of the bookcase block.
     * @return A CompletableFuture that completes when the deletion is finished.
     */
    CompletableFuture<Void> deleteBookcase(Location location);

    /**
     * Retrieves all items stored within a specific bookcase.
     * Note: Depending on implementation, items might be part of the Bookcase object itself.
     *
     * @param locationKey The location key of the bookcase.
     * @return A CompletableFuture containing a list of ItemStacks in the bookcase.
     */
    CompletableFuture<List<ItemStack>> getBookcaseItems(LocationKey locationKey);

    /**
     * Adds an item to a specific bookcase inventory slot.
     *
     * @param locationKey The location key of the bookcase.
     * @param item        The ItemStack to add.
     * @param slot        The inventory slot index.
     * @return A CompletableFuture that completes when the item is added.
     */
    CompletableFuture<Void> addItemToBookcase(LocationKey locationKey, ItemStack item, int slot);

    /**
     * Removes an item from a specific bookcase inventory slot.
     *
     * @param locationKey The location key of the bookcase.
     * @param slot        The inventory slot index to clear.
     * @return A CompletableFuture that completes when the item is removed.
     */
    CompletableFuture<Void> removeItemFromBookcase(LocationKey locationKey, int slot);

    // Potentially add methods for:
    // - Loading all bookcases in a chunk/world
    // - Checking if a location is a bookcase

} 