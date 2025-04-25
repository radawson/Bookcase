package org.clockworx.bookcase.database;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.entity.BookcaseEntity;
import org.clockworx.bookcase.entity.BookcaseItemEntity;
import org.clockworx.bookcase.entity.LocationKey;
import org.clockworx.bookcase.model.Bookcase;
import org.hibernate.Session;
import org.hibernate.Transaction;

/**
 * Hibernate implementation of the DatabaseManager interface for Bookcase.
 * Handles database operations using JPA/Hibernate entities.
 */
public class HibernateDatabaseManager implements DatabaseManager {
    private final BookcasePlugin plugin;

    public HibernateDatabaseManager(BookcasePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public CompletableFuture<Void> initialize() {
        // Flyway handles schema, HibernateConfig handles SessionFactory lazy init.
        plugin.getLogger().log(Level.INFO, "HibernateDatabaseManager initialized. Schema managed by Flyway.");
        // Trigger SessionFactory initialization early if desired
        try {
            HibernateConfig.getSessionFactory();
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to initialize Hibernate SessionFactory during DatabaseManager init", e);
            return CompletableFuture.failedFuture(e); // Fail the init future
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> shutdown() {
        // Centralized shutdown in HibernateConfig.shutdown() called by plugin.onDisable()
        plugin.getLogger().log(Level.INFO, "HibernateDatabaseManager shutdown requested (actual SessionFactory shutdown is centralized).");
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Bookcase> getBookcaseByLocation(Location location) {
        Objects.requireNonNull(location, "Location cannot be null");
        LocationKey key = new LocationKey(location);
        return CompletableFuture.supplyAsync(() -> {
            // Read operations don't necessarily need a transaction
            try (Session session = HibernateConfig.getSessionFactory().openSession()) {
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
            try (Session session = HibernateConfig.getSessionFactory().openSession()) {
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

    // Helper method to execute transactional code safely
    private <T> CompletableFuture<T> executeTransaction(TransactionFunction<T> function) {
        return CompletableFuture.supplyAsync(() -> {
            Transaction tx = null;
            try (Session session = HibernateConfig.getSessionFactory().openSession()) {
                tx = session.beginTransaction();
                T result = function.apply(session);
                tx.commit();
                return result;
            } catch (Exception e) {
                if (tx != null && tx.isActive()) {
                    try {
                        tx.rollback();
                    } catch (Exception rbEx) {
                        plugin.getLogger().log(Level.SEVERE, "Transaction rollback failed", rbEx);
                    }
                }
                plugin.getLogger().log(Level.SEVERE, "Database transaction failed", e);
                throw new RuntimeException("Database transaction failed", e);
            }
        });
    }

    // Helper functional interface for transactions
    @FunctionalInterface
    private interface TransactionFunction<T> {
        T apply(Session session) throws Exception;
    }

    // Simplified execute function for operations returning Void
    private CompletableFuture<Void> executeTransactionVoid(VoidTransactionFunction function) {
        return CompletableFuture.runAsync(() -> {
            Transaction tx = null;
            try (Session session = HibernateConfig.getSessionFactory().openSession()) {
                tx = session.beginTransaction();
                function.apply(session);
                tx.commit();
            } catch (Exception e) {
                if (tx != null && tx.isActive()) {
                    try {
                        tx.rollback();
                    } catch (Exception rbEx) {
                        plugin.getLogger().log(Level.SEVERE, "Transaction rollback failed", rbEx);
                    }
                }
                plugin.getLogger().log(Level.SEVERE, "Database transaction failed", e);
                throw new RuntimeException("Database transaction failed", e);
            }
        });
    }

    // Helper functional interface for void transactions
    @FunctionalInterface
    private interface VoidTransactionFunction {
        void apply(Session session) throws Exception;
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
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             BukkitObjectOutputStream dataOutput = new BukkitObjectOutputStream(outputStream)) {

            dataOutput.writeObject(item);
            return outputStream.toByteArray();

        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to serialize ItemStack: " + item.getType(), e);
            return null;
        }
    }

    private ItemStack deserializeItemStack(BookcaseItemEntity itemEntity) {
        if (itemEntity == null || itemEntity.getItemData() == null) return null;
        try (ByteArrayInputStream inputStream = new ByteArrayInputStream(itemEntity.getItemData());
             BukkitObjectInputStream dataInput = new BukkitObjectInputStream(inputStream)) {

            return (ItemStack) dataInput.readObject();

        } catch (IOException | ClassNotFoundException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to deserialize ItemStack from database for slot " + itemEntity.getSlot() + " at " + itemEntity.getBookcase().getLocationKey(), e);
            return null;
        }
    }
} 