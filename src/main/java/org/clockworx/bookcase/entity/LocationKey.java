package org.clockworx.bookcase.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * Represents the composite primary key for a Bookcase, based on its location.
 * This class is embeddable in JPA entities.
 */
@Embeddable
@Data // Lombok: Generates getters, setters, equals, hashCode, toString
@NoArgsConstructor // Lombok: Needed for JPA
@AllArgsConstructor // Lombok: Convenient constructor
public class LocationKey implements Serializable {

    private static final long serialVersionUID = 1L; // Recommended for Serializable classes

    @Column(name = "world_uuid", nullable = false, length = 36)
    private String worldUuid;

    @Column(name = "x", nullable = false)
    private int x;

    @Column(name = "y", nullable = false)
    private int y;

    @Column(name = "z", nullable = false)
    private int z;

    /**
     * Convenience constructor to create a LocationKey from a Bukkit Location.
     *
     * @param location The Bukkit Location.
     * @throws NullPointerException if location or its world is null.
     */
    public LocationKey(Location location) {
        Objects.requireNonNull(location, "Location cannot be null");
        World world = Objects.requireNonNull(location.getWorld(), "Location world cannot be null");
        this.worldUuid = world.getUID().toString();
        this.x = location.getBlockX();
        this.y = location.getBlockY();
        this.z = location.getBlockZ();
    }
    
    /**
     * Converts this LocationKey back to a Bukkit Location.
     *
     * @return The Bukkit Location, or null if the world UUID is invalid or the world is not loaded.
     */
    public Location toLocation() {
        try {
            UUID worldUID = UUID.fromString(this.worldUuid);
            World world = Bukkit.getWorld(worldUID);
            if (world == null) {
                // Log potentially? World might just not be loaded.
                return null;
            }
            return new Location(world, x, y, z);
        } catch (IllegalArgumentException e) {
            // Invalid UUID format
            return null;
        }
    }
} 