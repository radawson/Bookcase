package org.clockworx.bookcase.listener;

import org.bukkit.event.Listener;
import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.config.PluginConfig;
import org.clockworx.bookcase.database.DatabaseManager;
import org.clockworx.bookcase.inventory.InventoryManager;

import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.clockworx.bookcase.entity.LocationKey;
import org.clockworx.bookcase.model.Bookcase;

import java.util.concurrent.CompletionException;
import java.util.logging.Level;
import java.util.UUID;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.GameMode;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import java.util.Set;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.ChatColor;
import org.bukkit.Location;

/**
 * Handles player interactions related to bookcases.
 */
public class BookcaseListener implements Listener {

    private final BookcasePlugin plugin;
    private final DatabaseManager dbManager;
    private final PluginConfig config;
    private final Logger logger;
    private final InventoryManager inventoryManager;

    public BookcaseListener(BookcasePlugin plugin) {
        this.plugin = plugin;
        this.dbManager = plugin.getDatabaseManager();
        this.config = plugin.getPluginConfig();
        this.logger = plugin.getLogger();
        this.inventoryManager = plugin.getInventoryManager();
    }

    // Event handlers will go here
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        // Only handle right-clicks on blocks
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        // Ensure interaction is with the main hand to avoid double calls
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Block clickedBlock = event.getClickedBlock();
        if (clickedBlock == null || clickedBlock.getType() != Material.BOOKSHELF) {
            return;
        }

        Player player = event.getPlayer();
        LocationKey locationKey = new LocationKey(clickedBlock.getLocation());

        // Prevent default bookshelf interaction (if any future vanilla feature arises)
        // We might need to adjust this depending on how we open the inventory
        // event.setCancelled(true); 

        dbManager.getBookcaseByLocation(clickedBlock.getLocation()).thenAcceptAsync(bookcaseOpt -> {
            if (bookcaseOpt != null) {
                // --- Existing Bookcase --- 
                handleOpenBookcase(player, bookcaseOpt, event);
            } else {
                // --- Potential New Bookcase Creation --- 
                handleCreateBookcase(player, clickedBlock, event);
            }
        }).exceptionally(ex -> {
            logger.log(Level.SEVERE, "Error fetching bookcase data for interaction at " + locationKey, ex);
            player.sendMessage("§cAn error occurred while accessing the bookcase."); // User-friendly message
             if (ex instanceof CompletionException && ex.getCause() != null) {
                 logger.log(Level.SEVERE, "Caused by: ", ex.getCause());
             }
            return null;
        });
    }

    private void handleOpenBookcase(Player player, Bookcase bookcase, PlayerInteractEvent event) {
        logger.info("Handling open for existing bookcase at: " + bookcase.getLocation());
        // Check base permission
        if (!player.hasPermission("bookcase.use")) {
            player.sendMessage("§cYou don't have permission to use bookcases.");
            event.setCancelled(true);
            return;
        }

        // Check privacy and determine access level
        boolean canModify = true; // Assume modify access by default
        if (bookcase.isPrivate()) {
            // Allow owner or admins to modify
            if (!player.getUniqueId().equals(bookcase.getOwnerUuid()) && !player.hasPermission("bookcase.admin")) {
                 // player.sendMessage("§cThis bookcase is private.");
                 // TODO: Implement read-only view for private bookcases later - IMPLEMENTING NOW
                // event.setCancelled(true);
                // return;
                canModify = false; // Cannot modify, only view
            }
        }

        // Open the inventory (read-only if canModify is false)
        inventoryManager.openBookcaseInventory(player, bookcase, !canModify); 
        // Event is cancelled implicitly by opening the inventory (usually)
        // but keep explicit cancel just in case.
        event.setCancelled(true);
        logger.info("Player " + player.getName() + " allowed to open bookcase at " + bookcase.getLocation());
    }

    private void handleCreateBookcase(Player player, Block block, PlayerInteractEvent event) {
        // Check if player is sneaking to indicate creation intent
        if (!player.isSneaking()) {
            // Not sneaking and not an existing bookcase = normal bookshelf interaction
            return;
        }

        // Player is sneaking, attempt creation
        logger.info("Handling potential creation for bookcase at: " + block.getLocation());
        boolean canCreatePublic = player.hasPermission("bookcase.create.public");
        boolean canCreatePrivate = player.hasPermission("bookcase.create.private");

        if (!canCreatePublic && !canCreatePrivate) {
            player.sendMessage("§cYou don't have permission to create bookcases.");
            event.setCancelled(true);
            return;
        }

        // Determine privacy (default to public if both allowed, or use private if only that is allowed)
        boolean makePrivate = !canCreatePublic && canCreatePrivate; // Only make private if they can ONLY make private
        // TODO: Add command/config to choose privacy on creation if both perms exist?

        UUID owner = makePrivate ? player.getUniqueId() : null;
        Bookcase newBookcase = new Bookcase(block.getLocation(), owner, makePrivate);

        dbManager.saveBookcase(newBookcase).thenRunAsync(() -> {
            if (makePrivate) {
                player.sendMessage("§aPrivate bookcase created!");
            } else {
                player.sendMessage("§aPublic bookcase created!");
            }
            // Open the empty inventory immediately after creation
            inventoryManager.openBookcaseInventory(player, newBookcase, false);
            logger.info("Player " + player.getName() + " created a " + (makePrivate ? "private" : "public") + " bookcase at " + block.getLocation());

        }).exceptionally(ex -> {
            logger.log(Level.SEVERE, "Failed to save new bookcase at " + block.getLocation(), ex);
            player.sendMessage("§cFailed to create bookcase due to a database error.");
            return null;
        });

        event.setCancelled(true); // Prevent any potential default actions
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) // High priority to act before other plugins potentially drop items
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.BOOKSHELF) {
            return;
        }

        Player player = event.getPlayer();
        LocationKey locationKey = new LocationKey(block.getLocation());

        // Check if it's a registered bookcase - this needs to block if we need to check perms/drop items
        try {
            Bookcase bookcase = dbManager.getBookcaseByLocation(block.getLocation()).join(); // Blocking call needed here

            if (bookcase != null) {
                // It is a registered bookcase, handle destruction
                logger.info("Player " + player.getName() + " attempting to break bookcase at " + locationKey);

                // Permission check (Owner or Admin)
                boolean canBreak = player.getUniqueId().equals(bookcase.getOwnerUuid()) || player.hasPermission("bookcase.admin");
                // TODO: Add specific bookcase.destroy permission?

                if (!canBreak) {
                    player.sendMessage("§cYou don't have permission to break this bookcase.");
                    event.setCancelled(true);
                    return;
                }

                // Allowed to break - drop items and delete from DB
                // Drop items (if not creative mode)
                if (player.getGameMode() != GameMode.CREATIVE && bookcase.getItems() != null) {
                    Location dropLocation = block.getLocation().add(0.5, 0.5, 0.5); // Center of block
                    for (ItemStack item : bookcase.getItems()) {
                        if (item != null && item.getType() != Material.AIR) {
                            block.getWorld().dropItemNaturally(dropLocation, item);
                        }
                    }
                    logger.info("Dropped items for broken bookcase at " + locationKey);
                }

                // Delete from database (asynchronously)
                dbManager.deleteBookcase(block.getLocation()).thenRunAsync(() -> {
                    logger.info("Deleted bookcase record from DB for location: " + locationKey);
                    player.sendMessage("§aBookcase destroyed.");
                }).exceptionally(ex -> {
                    logger.log(Level.SEVERE, "Failed to delete bookcase from DB at " + locationKey, ex);
                    player.sendMessage("§cBookcase broken, but failed to remove database record. Please report this.");
                    // Don't cancel the break if DB delete fails, block is already gone
                    return null;
                });

                // Let the block break proceed naturally now
            }
            // If bookcase is null, it's just a normal bookshelf, do nothing extra.

        } catch (Exception e) {
            // Handle potential exceptions during the blocking DB call
            logger.log(Level.SEVERE, "Error checking bookcase status during block break at " + locationKey, e);
            player.sendMessage("§cAn error occurred while checking the bookcase status. Block break cancelled.");
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory clickedInventory = event.getClickedInventory();
        Inventory topInventory = event.getView().getTopInventory();

        // Check if the interaction is within one of our bookcase inventories
        if (!inventoryManager.isBookcaseInventory(topInventory)) {
            return;
        }

        // At this point, we know the top inventory IS a bookcase inventory.
        LocationKey locationKey = inventoryManager.getLocationKeyForInventory(topInventory);
        if (locationKey == null) { // Should not happen if isBookcaseInventory is true, but safety check
            logger.warning("Inventory identified as bookcase but no LocationKey found.");
            event.setCancelled(true); // Prevent interaction if state is inconsistent
            return;
        }

        Player player = (Player) event.getWhoClicked();
        ItemStack cursorItem = event.getCursor(); // Item on cursor
        ItemStack currentItem = event.getCurrentItem(); // Item in clicked slot

        // --- Item Type Validation --- 
        // Check item being placed (either from cursor or shift-click result)
        ItemStack itemToCheck = null;
        boolean isMovingIntoBookcase = clickedInventory != null && clickedInventory.equals(topInventory);
        boolean isMovingOutOfBookcase = clickedInventory != null && clickedInventory.equals(topInventory) && event.getCursor() != null && event.getCursor().getType() != Material.AIR;
        boolean isShiftClickingIn = clickedInventory != null && !clickedInventory.equals(topInventory) && event.getAction().name().contains("MOVE_TO_OTHER_INVENTORY");
        boolean isShiftClickingOut = clickedInventory != null && clickedInventory.equals(topInventory) && event.getAction().name().contains("MOVE_TO_OTHER_INVENTORY");

        if (isMovingIntoBookcase && cursorItem != null && cursorItem.getType() != Material.AIR) {
            itemToCheck = cursorItem;
        } else if (isShiftClickingIn && currentItem != null && currentItem.getType() != Material.AIR) {
            itemToCheck = currentItem;
        }

        if (itemToCheck != null) {
            Set<Material> allowed = config.getAllowedItems();
            if (!allowed.contains(itemToCheck.getType())) {
                player.sendMessage("§cThis bookcase only accepts these items: " + allowed.toString());
                event.setCancelled(true);
                return;
            }
        }

        // --- Read-Only Check --- 
        if (inventoryManager.isReadOnly(topInventory)) {
            player.sendMessage(ChatColor.RED + "This bookcase is currently read-only.");
            event.setCancelled(true);
            return;
        }

        // --- Privacy/Permission Checks --- 
        // Check if taking items from a private bookcase
        Bookcase bookcase = dbManager.getBookcaseByLocation(locationKey.toLocation()).join(); // Blocking needed for perm check
        if (bookcase == null) {
            logger.warning("Bookcase data disappeared during inventory click for " + locationKey);
            event.setCancelled(true);
            return;
        }

        if (bookcase.isPrivate()) {
             boolean canModify = player.getUniqueId().equals(bookcase.getOwnerUuid()) || player.hasPermission("bookcase.admin");
              if (!canModify) {
                 // This specific check might be redundant now because of the isReadOnly check above,
                 // but kept for clarity / potential future granularity.
                  // If the player doesn't have modify permissions on a private bookcase,
                  // cancel ANY action that moves items OUT of the bookcase inventory or modifies it.
                 
                // Is the click inside the bookcase inventory?
                 if (isMovingIntoBookcase) { 
                     // Allow placing items in (already validated type above), but not taking/swapping out
                     if (currentItem != null && currentItem.getType() != Material.AIR) {
                         event.setCancelled(true);
                         player.sendMessage("§cYou can only view items in this private bookcase.");
                         return;
                     }
                 } else if (clickedInventory != null && clickedInventory.equals(topInventory)) {
                     // Clicking inside the bookcase inventory itself (not placing from player inv)
                     event.setCancelled(true);
                     player.sendMessage("§cYou can only view items in this private bookcase.");
                     return;
                 }
                // Allow taking items from player inventory (isMovingIntoBookcase is false, isShiftClickingIn is false)
             }
        }
        // If public or private and has perms, allow the interaction (item type check already done)
        // The InventoryCloseEvent will handle saving.
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory inventory = event.getInventory();
        // Check if it's our managed inventory
        if (inventoryManager.isBookcaseInventory(inventory)) {
            // The inventory manager handles saving and untracking
            inventoryManager.saveInventory(inventory);
        }
    }

} 