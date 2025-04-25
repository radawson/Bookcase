package org.clockworx.bookcase.model;

import java.util.List;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Domain object representing a Bookcase and its state.
 * Used for business logic and passed to/from the DatabaseManager.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Bookcase {
    private Location location;
    private UUID ownerUuid;
    private boolean isPrivate;
    // Items might be loaded separately or included here depending on use case
    private List<ItemStack> items; // Or potentially Map<Integer, ItemStack>

    // Convenience constructor without items
    public Bookcase(Location location, UUID ownerUuid, boolean isPrivate) {
        this.location = location;
        this.ownerUuid = ownerUuid;
        this.isPrivate = isPrivate;
        // Initialize items list?
    }
} 