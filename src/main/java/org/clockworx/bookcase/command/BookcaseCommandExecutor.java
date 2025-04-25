package org.clockworx.bookcase.command;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.clockworx.bookcase.BookcasePlugin;
import org.clockworx.bookcase.config.PluginConfig;
import org.clockworx.bookcase.database.DatabaseManager;
import org.clockworx.bookcase.entity.LocationKey;
import org.clockworx.bookcase.inventory.InventoryManager;
import org.clockworx.bookcase.model.Bookcase;
import org.jetbrains.annotations.NotNull;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Handles the /bookcase command and its subcommands.
 */
public class BookcaseCommandExecutor implements CommandExecutor {

    private final BookcasePlugin plugin;
    private final PluginConfig config;
    private final DatabaseManager dbManager;
    private final InventoryManager inventoryManager;
    private final Logger logger;

    public BookcaseCommandExecutor(BookcasePlugin plugin) {
        this.plugin = plugin;
        this.config = plugin.getPluginConfig();
        this.dbManager = plugin.getDatabaseManager();
        this.inventoryManager = plugin.getInventoryManager();
        this.logger = plugin.getLogger();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            // TODO: Show help message
            sender.sendMessage(Component.text("Usage: /" + label + " <reload|public|private|setowner|spy|info>", NamedTextColor.YELLOW));
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "reload":
                return handleReload(sender);
            case "public":
                return handleSetPublic(sender);
            case "private":
                return handleSetPrivate(sender);
            case "setowner":
                return handleSetOwner(sender, args);
            case "spy":
                 return handleSpy(sender);
            case "info":
                return handleInfoCommand(sender);
            default:
                sender.sendMessage(Component.text("Unknown subcommand: " + args[0], NamedTextColor.RED));
                return false; // Indicates incorrect usage according to Bukkit convention
        }
    }

    // --- Subcommand Handlers ---

    private boolean handleReload(CommandSender sender) {
        if (!sender.hasPermission("bookcase.admin")) {
            sender.sendMessage(Component.text("You do not have permission to reload the configuration.", NamedTextColor.RED));
            return true;
        }

        try {
            plugin.reloadConfig(); // Bukkit method to reload config.yml
            config.load(); // Reload our cached config values
            sender.sendMessage(Component.text("Bookcase configuration reloaded.", NamedTextColor.GREEN));
            logger.info("Bookcase configuration reloaded by " + sender.getName());
        } catch (Exception e) {
            sender.sendMessage(Component.text("An error occurred while reloading the configuration. Check console.", NamedTextColor.RED));
            logger.log(Level.SEVERE, "Error reloading configuration", e);
        }
        return true;
    }

    private boolean handleSetPublic(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("This command can only be run by a player.", NamedTextColor.RED));
            return true;
        }

        getTargetedBookcase(player).thenAcceptAsync(bookcase -> {
            if (bookcase == null) return; // Error message already sent by helper

            // Check ownership or admin perm
            if (!player.getUniqueId().equals(bookcase.getOwnerUuid()) && !player.hasPermission("bookcase.admin")) {
                player.sendMessage(Component.text("You don't own this bookcase or have permission to modify it.", NamedTextColor.RED));
                return;
            }

            if (!bookcase.isPrivate() && bookcase.getOwnerUuid() == null) {
                player.sendMessage(Component.text("This bookcase is already public.", NamedTextColor.YELLOW));
                return;
            }

            // Update bookcase object
            bookcase.setPrivate(false);
            bookcase.setOwnerUuid(null); // Public bookcases have no owner

            // Save changes
            dbManager.saveBookcase(bookcase).thenRunAsync(() -> {
                player.sendMessage(Component.text("Bookcase set to public.", NamedTextColor.GREEN));
                logger.info("Bookcase at " + bookcase.getLocation() + " set to public by " + player.getName());
            }).exceptionally(ex -> {
                logger.log(Level.SEVERE, "Failed to save bookcase privacy change (public) at " + bookcase.getLocation(), ex);
                player.sendMessage(Component.text("Failed to update bookcase privacy due to a database error.", NamedTextColor.RED));
                return null;
            });
        }).exceptionally(ex -> {
             // Handle exceptions from getTargetedBookcase itself (already logged, message sent)
            logger.log(Level.FINE, "Exception handled from getTargetedBookcase in setPublic: " + ex.getMessage());
            return null;
        });

        return true;
    }

    private boolean handleSetPrivate(CommandSender sender) {
         if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("This command can only be run by a player.", NamedTextColor.RED));
            return true;
        }

         getTargetedBookcase(player).thenAcceptAsync(bookcase -> {
            if (bookcase == null) return; // Error message already sent by helper

            // Check ownership or admin perm
            if (bookcase.getOwnerUuid() != null && !player.getUniqueId().equals(bookcase.getOwnerUuid()) && !player.hasPermission("bookcase.admin")) {
                player.sendMessage(Component.text("You don't own this bookcase or have permission to modify it.", NamedTextColor.RED));
                return;
            }

             if (bookcase.isPrivate() && player.getUniqueId().equals(bookcase.getOwnerUuid())) {
                player.sendMessage(Component.text("This bookcase is already private and owned by you.", NamedTextColor.YELLOW));
                return;
            }

            // Update bookcase object
            bookcase.setPrivate(true);
            bookcase.setOwnerUuid(player.getUniqueId()); // Set owner to current player

            // Save changes
            dbManager.saveBookcase(bookcase).thenRunAsync(() -> {
                player.sendMessage(Component.text("Bookcase set to private (owned by you).", NamedTextColor.GREEN));
                logger.info("Bookcase at " + bookcase.getLocation() + " set to private by " + player.getName());
            }).exceptionally(ex -> {
                logger.log(Level.SEVERE, "Failed to save bookcase privacy change (private) at " + bookcase.getLocation(), ex);
                player.sendMessage(Component.text("Failed to update bookcase privacy due to a database error.", NamedTextColor.RED));
                return null;
            });
        }).exceptionally(ex -> {
            logger.log(Level.FINE, "Exception handled from getTargetedBookcase in setPrivate: " + ex.getMessage());
             return null;
         });

        return true;
    }
    
    private boolean handleSetOwner(CommandSender sender, String[] args) {
         if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("This command can only be run by a player.", NamedTextColor.RED));
            return true;
        }
        
        if (!player.hasPermission("bookcase.admin")) {
            sender.sendMessage(Component.text("You do not have permission to change bookcase owners.", NamedTextColor.RED));
            return true;
        }

        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /bookcase setowner <player_name>", NamedTextColor.RED));
            return false;
        }

        String targetPlayerName = args[1];
        OfflinePlayer targetPlayer = Bukkit.getOfflinePlayer(targetPlayerName); // Use OfflinePlayer to allow setting owner when offline

        if (!targetPlayer.hasPlayedBefore() && !targetPlayer.isOnline()) {
            // Note: getOfflinePlayer can return a player object even if they never joined.
            // hasPlayedBefore is a good check.
             sender.sendMessage(Component.text("Player '" + targetPlayerName + "' not found or has never played on this server.", NamedTextColor.RED));
             return true;
        }

        UUID targetUuid = targetPlayer.getUniqueId();

         getTargetedBookcase(player).thenAcceptAsync(bookcase -> {
            if (bookcase == null) return; // Error message already sent by helper
            
            if (!bookcase.isPrivate()) {
                 player.sendMessage(Component.text("You can only set the owner of a private bookcase.", NamedTextColor.RED));
                 player.sendMessage(Component.text("Use /bookcase private first if needed.", NamedTextColor.YELLOW));
                return;
            }
            
             if (targetUuid.equals(bookcase.getOwnerUuid())) {
                player.sendMessage(Component.text("This bookcase is already owned by " + targetPlayer.getName() + ".", NamedTextColor.YELLOW));
                return;
            }

            // Update bookcase object
            bookcase.setOwnerUuid(targetUuid);

            // Save changes
            dbManager.saveBookcase(bookcase).thenRunAsync(() -> {
                player.sendMessage(Component.text("Bookcase owner set to " + targetPlayer.getName() + ".", NamedTextColor.GREEN));
                logger.info("Bookcase ownership at " + bookcase.getLocation() + " changed to " + targetPlayer.getName() + " ("+targetUuid+") by " + player.getName());
            }).exceptionally(ex -> {
                logger.log(Level.SEVERE, "Failed to save bookcase owner change at " + bookcase.getLocation(), ex);
                player.sendMessage(Component.text("Failed to update bookcase owner due to a database error.", NamedTextColor.RED));
                return null;
            });
        }).exceptionally(ex -> {
            logger.log(Level.FINE, "Exception handled from getTargetedBookcase in setOwner: " + ex.getMessage());
            return null;
        });

        return true;
    }
    
    private boolean handleSpy(CommandSender sender) {
         if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("This command can only be run by a player.", NamedTextColor.RED));
            return true;
        }
        
        if (!player.hasPermission("bookcase.admin")) { // Consider separate bookcase.spy permission?
            sender.sendMessage(Component.text("You do not have permission to spy on bookcases.", NamedTextColor.RED));
            return true;
        }

        getTargetedBookcase(player).thenAcceptAsync(bookcase -> {
            if (bookcase == null) return; // Error message already sent by helper

            // TODO: Implement read-only inventory view
            // For now, just open the normal inventory
            inventoryManager.openBookcaseInventory(player, bookcase, true); // Open as read-only
            player.sendMessage(Component.text("Spying on bookcase at " + bookcase.getLocation() + " (read-only).", NamedTextColor.YELLOW));
            logger.info("Player " + player.getName() + " spying on bookcase at " + bookcase.getLocation());
            
        }).exceptionally(ex -> {
            logger.log(Level.FINE, "Exception handled from getTargetedBookcase in spy: " + ex.getMessage());
             return null;
         });

        return true;
    }

    private boolean handleInfoCommand(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("This command can only be run by a player.", NamedTextColor.RED));
            return true;
        }

        Block targetBlock = player.getTargetBlockExact(5); // Max distance 5 blocks
        if (targetBlock == null || targetBlock.getType() != Material.BOOKSHELF) {
            player.sendMessage(Component.text("You must be looking directly at a bookshelf.", NamedTextColor.RED));
            return true;
        }

        LocationKey locationKey = new LocationKey(targetBlock.getLocation());
        plugin.getDatabaseManager().getBookcaseByLocation(targetBlock.getLocation())
            .thenAcceptAsync((Bookcase bookcase) -> {
                if (bookcase == null) {
                    // Schedule message back to main thread
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        player.sendMessage(Component.text("This bookshelf is not a registered bookcase.", NamedTextColor.YELLOW));
                    });
                    return;
                }

                // Fetch owner name (asynchronously, potentially blocking)
                String ownerName = "None (Public)";
                if (bookcase.getOwnerUuid() != null) {
                    OfflinePlayer owner = Bukkit.getOfflinePlayer(bookcase.getOwnerUuid());
                    ownerName = owner.getName() != null ? owner.getName() : "Unknown (" + bookcase.getOwnerUuid().toString() + ")";
                }
                final String finalOwnerName = ownerName; // Final for lambda

                // Format message and send on main thread
                String privacy = bookcase.isPrivate() ? "Private" : "Public";
                Component header = Component.text()
                    .color(NamedTextColor.GOLD)
                    .append(Component.text(String.format("--- Bookcase Info [%d, %d, %d] ---",
                                          targetBlock.getX(), targetBlock.getY(), targetBlock.getZ())))
                    .build();
                Component ownerLine = Component.text()
                    .color(NamedTextColor.GRAY)
                    .append(Component.text("Owner: "))
                    .append(Component.text(finalOwnerName, NamedTextColor.WHITE))
                    .build();
                Component statusLine = Component.text()
                     .color(NamedTextColor.GRAY)
                     .append(Component.text("Status: "))
                     .append(Component.text(privacy, NamedTextColor.WHITE))
                     .build();

                Bukkit.getScheduler().runTask(plugin, () -> {
                    player.sendMessage(header);
                    player.sendMessage(ownerLine);
                    player.sendMessage(statusLine);
                });

            })
            .exceptionally(ex -> {
                plugin.getLogger().log(Level.SEVERE, "Error fetching bookcase info for " + player.getName() + " at " + locationKey, ex);
                 Bukkit.getScheduler().runTask(plugin, () -> {
                    player.sendMessage(Component.text("An error occurred while retrieving bookcase information.", NamedTextColor.RED));
                 });
                return null;
            });

        return true;
    }

    // --- Helper Methods (e.g., getting targeted bookcase) ---
    
    /**
     * Gets the bookcase the player is currently looking at within a short range.
     *
     * @param player The player whose target to check.
     * @return A CompletableFuture containing the Bookcase if found, or null otherwise.
     *         The future completes exceptionally if a database error occurs.
     */
    private CompletableFuture<Bookcase> getTargetedBookcase(Player player) {
        Block targetBlock = player.getTargetBlockExact(5); // Max distance of 5 blocks

        if (targetBlock == null || targetBlock.getType() != Material.BOOKSHELF) {
            player.sendMessage(Component.text("You must be looking directly at a bookshelf.", NamedTextColor.RED));
            return CompletableFuture.completedFuture(null); // Complete with null if no target
        }

        LocationKey key = new LocationKey(targetBlock.getLocation());
        // Asynchronously fetch the bookcase data
        return dbManager.getBookcaseByLocation(targetBlock.getLocation())
            .thenApply(bookcaseOpt -> {
                if (bookcaseOpt == null) {
                    player.sendMessage(Component.text("The bookshelf you are looking at is not a registered bookcase.", NamedTextColor.RED));
                    return null;
                }
                return bookcaseOpt;
            })
            .exceptionally(ex -> {
                logger.log(Level.SEVERE, "Error fetching targeted bookcase at " + key, ex);
                player.sendMessage(Component.text("An error occurred while checking the bookcase.", NamedTextColor.RED));
                // Propagate the exception within the future
                throw new RuntimeException("Database error fetching bookcase", ex);
            });
    }

} 