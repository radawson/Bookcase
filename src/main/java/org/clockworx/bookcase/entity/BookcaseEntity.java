package org.clockworx.bookcase.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * JPA Entity representing a Bookcase stored in the database.
 *
 * <p>The physical table name is {@code {tablePrefix}BookcaseEntity}. Hibernate
 * applies the configured prefix through {@code PrefixPhysicalNamingStrategy};
 * Flyway creates the same name from the {@code ${tablePrefix}} placeholder.
 * With the default prefix {@code bookcase_} the table is
 * {@code bookcase_BookcaseEntity}.</p>
 */
@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BookcaseEntity {

    @EmbeddedId
    @AttributeOverrides({
        @AttributeOverride(name = "worldUuid", column = @Column(name = "world_uuid")),
        @AttributeOverride(name = "x", column = @Column(name = "x")),
        @AttributeOverride(name = "y", column = @Column(name = "y")),
        @AttributeOverride(name = "z", column = @Column(name = "z"))
    })
    private LocationKey locationKey;

    @Column(name = "owner_uuid", length = 36)
    private String ownerUuid; // Store UUID as String

    @Column(name = "is_private", nullable = false)
    private boolean isPrivate;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // Relationship to items stored in this bookcase
    // Eager fetch might be okay for small inventories, consider LAZY for potentially large ones.
    // CascadeType.ALL ensures items are saved/updated/deleted with the bookcase.
    // orphanRemoval=true ensures items removed from this list are deleted from the DB.
    @OneToMany(mappedBy = "bookcase", cascade = CascadeType.ALL, fetch = FetchType.EAGER, orphanRemoval = true)
    @MapKey(name = "slot") // Use the slot number as the key in the map (if using Map instead of List)
    private List<BookcaseItemEntity> items = new ArrayList<>();

    // --- Convenience Methods ---

    public UUID getOwnerUuid() {
        return ownerUuid != null ? UUID.fromString(ownerUuid) : null;
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.ownerUuid = ownerUuid != null ? ownerUuid.toString() : null;
    }

    // Consider adding methods to add/remove items safely if needed
    public void addItem(BookcaseItemEntity item) {
        items.add(item);
        item.setBookcase(this); // Maintain bidirectional link
    }

    public void removeItem(BookcaseItemEntity item) {
        items.remove(item);
        item.setBookcase(null); // Break link
    }
} 