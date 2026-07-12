package org.clockworx.bookcase.database;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.stream.Collectors;

import java.util.concurrent.Executor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.entity.BookcaseEntity;
import org.clockworx.bookcase.entity.BookcaseItemEntity;
import org.clockworx.bookcase.entity.LocationKey;
import org.clockworx.bookcase.model.Bookcase;
import org.clockworx.data.hibernate.HibernateSessionManager;
import org.hibernate.Session;

/**
 * Hibernate implementation of the DatabaseManager interface for Bookcase.
 * Handles database operations using JPA/Hibernate entities.
 *
 * <p>Session/transaction infrastructure is provided by the shared clockworx-data
 * library ({@link HibernateSessionManager}), which owns the lazily initialized
 * SessionFactory and provides async transaction helpers with shutdown guards.
 * This class contributes the Bookcase-specific entities, queries, ItemStack
 * serialization, and entity/domain conversions.</p>
 */
public class HibernateDatabaseManager implements DatabaseManager {
    private final BookcasePlugin plugin;

    /** Shared session/transaction manager from the clockworx-data library. */
    private final HibernateSessionManager sessions;

    /**
     * Dedicated daemon pool for all DB work. NOT Bukkit's async scheduler: scheduler async tasks are
     * only dispatched once the server ticks (after onEnable), so a DB future joined during enable would
     * deadlock the main thread. A plain executor runs immediately at both enable- and run-time.
     */
    private final java.util.concurrent.ExecutorService dbPool =
            java.util.concurrent.Executors.newCachedThreadPool(r -> {
                Thread th = new Thread(r, "bookcase-db");
                th.setDaemon(true);
                return th;
            });

    public HibernateDatabaseManager(BookcasePlugin plugin) {
        this.plugin = plugin;
        Executor asyncExecutor = task -> {
            try {
                dbPool.execute(task);
            } catch (java.util.concurrent.RejectedExecutionException e) {
                task.run(); // pool shut down during disable — run inline
            }
        };
        this.sessions = new HibernateSessionManager(
                plugin.getPluginConfig().getDatabaseSettings(),
                List.of(BookcaseEntity.class, BookcaseItemEntity.class),
                asyncExecutor,
                plugin.getLogger());
    }

    /**
     * @return true once shutdown of the shared session manager has begun
     */
    private boolean isShuttingDown() {
        return sessions != null && sessions.isShuttingDown();
    }

    @Override
    public CompletableFuture<Void> initialize() {
        // Flyway handles schema; the shared session manager handles SessionFactory init.
        plugin.getLogger().log(Level.INFO, "HibernateDatabaseManager initialized. Schema managed by Flyway.");
        // Trigger SessionFactory initialization early to fail fast on misconfiguration
        try {
            sessions.getSessionFactory();
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to initialize Hibernate SessionFactory during DatabaseManager init", e);
            return CompletableFuture.failedFuture(e); // Fail the init future
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> shutdown() {
        // Closes the shared SessionFactory (and its connection pool) and marks the
        // manager as shutting down so in-flight operations short-circuit safely.
        sessions.shutdown();
        dbPool.shutdown();
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Bookcase> getBookcaseByLocation(Location location) {
        Objects.requireNonNull(location, "Location cannot be null");
        LocationKey key = new LocationKey(location);
        return CompletableFuture.supplyAsync(() -> {
            // Read operations don't necessarily need a transaction
            try (Session session = sessions.getSessionFactory().openSession()) {
                BookcaseEntity entity = session.get(BookcaseEntity.class, key);
                return entity != null ? convertToBookcase(entity) : null;
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to get bookcase at " + key, e);
                throw new RuntimeException("Failed to get bookcase", e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> saveBookcase(Bookcase bookcase) {
        Objects.requireNonNull(bookcase, "Bookcase cannot be null");
        Objects.requireNonNull(bookcase.getLocation(), "Bookcase location cannot be null");
        return executeTransactionVoid(session -> {
            BookcaseEntity entity = convertToEntity(bookcase);
            session.merge(entity); // Handles both insert and update
        });
    }

    @Override
    public CompletableFuture<Void> deleteBookcase(Location location) {
        Objects.requireNonNull(location, "Location cannot be null");
        LocationKey key = new LocationKey(location);
        return executeTransactionVoid(session -> {
            // Fetch the entity first to ensure cascade deletion works correctly
            BookcaseEntity entity = session.get(BookcaseEntity.class, key);
            if (entity != null) {
                session.remove(entity); // This should cascade to BookcaseItemEntity due to CascadeType.ALL and orphanRemoval=true
            }
        });
    }

    @Override
    public CompletableFuture<List<ItemStack>> getBookcaseItems(LocationKey locationKey) {
        Objects.requireNonNull(locationKey, "LocationKey cannot be null");
        return CompletableFuture.supplyAsync(() -> {
            try (Session session = sessions.getSessionFactory().openSession()) {
                // Fetch the bookcase and its items (EAGER fetch in BookcaseEntity helps here)
                BookcaseEntity bookcaseEntity = session.get(BookcaseEntity.class, locationKey);
                if (bookcaseEntity == null) {
                    return new ArrayList<>(); // Return empty list if bookcase doesn't exist
                }
                // Deserialize items
                return bookcaseEntity.getItems().stream()
                    .map(itemEntity -> this.deserializeItemStack(itemEntity))
                    .filter(Objects::nonNull) // Filter out items that failed deserialization
                    .collect(Collectors.toList());
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to get items for bookcase " + locationKey, e);
                throw new RuntimeException("Failed to get bookcase items", e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> addItemToBookcase(LocationKey locationKey, ItemStack item, int slot) {
        Objects.requireNonNull(locationKey, "LocationKey cannot be null");
        Objects.requireNonNull(item, "ItemStack cannot be null");
        if (slot < 0) { // Add validation based on inventory size later
            return CompletableFuture.failedFuture(new IllegalArgumentException("Slot index cannot be negative"));
        }

        byte[] itemData = serializeItemStack(item);
        if (itemData == null) {
            return CompletableFuture.failedFuture(new IOException("Failed to serialize ItemStack"));
        }

        return executeTransactionVoid(session -> {
            BookcaseEntity bookcaseEntity = session.get(BookcaseEntity.class, locationKey);
            if (bookcaseEntity == null) {
                throw new IllegalArgumentException("Bookcase not found at location: " + locationKey);
            }

            // Check if item already exists in slot, update if so
            BookcaseItemEntity itemEntity = findItemEntityBySlot(bookcaseEntity, slot);
            if (itemEntity != null) {
                itemEntity.setItemData(itemData);
                // addedAt timestamp won't update automatically, might need manual update if desired
                session.merge(itemEntity);
            } else {
                // Create new item entity and add it
                itemEntity = new BookcaseItemEntity();
                itemEntity.setBookcase(bookcaseEntity); // Set the relationship
                itemEntity.setSlot(slot);
                itemEntity.setItemData(itemData);
                // Use the BookcaseEntity's add method to maintain bidirectional link and list
                bookcaseEntity.addItem(itemEntity);
                // Persisting the BookcaseEntity should cascade save the new item
                session.merge(bookcaseEntity); 
                // Alternatively, persist the itemEntity directly: session.persist(itemEntity);
            }
        });
    }

    @Override
    public CompletableFuture<Void> removeItemFromBookcase(LocationKey locationKey, int slot) {
        Objects.requireNonNull(locationKey, "LocationKey cannot be null");
        if (slot < 0) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Slot index cannot be negative"));
        }

        return executeTransactionVoid(session -> {
            BookcaseEntity bookcaseEntity = session.get(BookcaseEntity.class, locationKey);
            if (bookcaseEntity == null) {
                 plugin.getLogger().log(Level.WARNING, "Attempted to remove item from non-existent bookcase: " + locationKey);
                 return; // Or throw exception?
            }
            
            // Find the item entity by slot
            BookcaseItemEntity itemToRemove = findItemEntityBySlot(bookcaseEntity, slot);

            if (itemToRemove != null) {
                // Use the BookcaseEntity's remove method to handle list and break link
                bookcaseEntity.removeItem(itemToRemove); 
                // Because of orphanRemoval=true and CascadeType.ALL, merging the bookcaseEntity
                // should trigger the deletion of the removed item entity.
                session.merge(bookcaseEntity);
                // Alternatively, remove the item entity directly: session.remove(itemToRemove);
            } else {
                 plugin.getLogger().log(Level.WARNING, "Attempted to remove item from empty slot " + slot + " in bookcase: " + locationKey);
            }
        });
    }

    // --- Helper Methods ---

    private BookcaseItemEntity findItemEntityBySlot(BookcaseEntity bookcaseEntity, int slot) {
         return bookcaseEntity.getItems().stream()
                .filter(item -> item.getSlot() == slot)
                .findFirst()
                .orElse(null);
    }

    // Helper method to execute transactional code safely via the shared session manager
    private <T> CompletableFuture<T> executeTransaction(HibernateSessionManager.TransactionFunction<T> function) {
        return sessions.executeTransaction(function);
    }

    // Simplified execute function for operations returning Void via the shared session manager
    private CompletableFuture<Void> executeTransactionVoid(HibernateSessionManager.VoidTransactionFunction function) {
        return sessions.executeTransactionVoid(function);
    }

    // --- Conversion Methods ---

    private Bookcase convertToBookcase(BookcaseEntity entity) {
        if (entity == null) return null;
        Location location = entity.getLocationKey() != null ?
                new Location(Bukkit.getWorld(UUID.fromString(entity.getLocationKey().getWorldUuid())),
                             entity.getLocationKey().getX(),
                             entity.getLocationKey().getY(),
                             entity.getLocationKey().getZ()) :
                null;

        List<ItemStack> items = entity.getItems().stream()
                .map(itemEntity -> this.deserializeItemStack(itemEntity))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        return new Bookcase(location, entity.getOwnerUuid(), entity.isPrivate(), items);
    }

    private BookcaseEntity convertToEntity(Bookcase bookcase) {
        if (bookcase == null || bookcase.getLocation() == null) return null;

        LocationKey key = new LocationKey(bookcase.getLocation());
        BookcaseEntity entity = new BookcaseEntity();
        entity.setLocationKey(key);
        entity.setOwnerUuid(bookcase.getOwnerUuid());
        entity.setPrivate(bookcase.isPrivate());
        // Timestamps (createdAt, updatedAt) are handled by annotations

        // Handle items - Convert domain ItemStacks back to entities
        if (bookcase.getItems() != null) {
             List<BookcaseItemEntity> itemEntities = new ArrayList<>();
             for (int i = 0; i < bookcase.getItems().size(); i++) {
                 ItemStack itemStack = bookcase.getItems().get(i);
                 if (itemStack != null) {
                     byte[] data = serializeItemStack(itemStack);
                     if (data != null) {
                        BookcaseItemEntity itemEntity = new BookcaseItemEntity();
                        itemEntity.setBookcase(entity); // Set back-reference
                        itemEntity.setSlot(i);
                        itemEntity.setItemData(data);
                        itemEntities.add(itemEntity);
                     }
                 }
             }
            entity.setItems(itemEntities);
        }

        return entity;
    }

    // --- ItemStack Serialization ---

    private byte[] serializeItemStack(ItemStack item) {
        if (item == null) return null;
        try {
             // Use modern Paper API serialization
            return item.serializeAsBytes();
        } catch (Exception e) { // Catch broader exceptions just in case
            plugin.getLogger().log(Level.SEVERE, "Failed to serialize ItemStack: " + item.getType(), e);
            return null;
        }
    }

    private ItemStack deserializeItemStack(BookcaseItemEntity itemEntity) {
        if (itemEntity == null || itemEntity.getItemData() == null) return null;
        try {
            // Use modern Paper API deserialization
            return ItemStack.deserializeBytes(itemEntity.getItemData());
        } catch (Exception e) { // Catch broader exceptions, e.g., IllegalArgumentException
            plugin.getLogger().log(Level.SEVERE, "Failed to deserialize ItemStack from database for slot " + itemEntity.getSlot() + " at " + (itemEntity.getBookcase() != null ? itemEntity.getBookcase().getLocationKey() : "<unknown bookcase>"), e);
            return null;
        }
    }
} 