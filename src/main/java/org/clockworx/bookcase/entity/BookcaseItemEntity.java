package org.clockworx.bookcase.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.io.Serializable;
import java.time.Instant;

/**
 * JPA Entity representing an item stored within a Bookcase.
 *
 * <p>The physical table name is {@code {tablePrefix}BookcaseItemEntity}. Hibernate
 * applies the configured prefix through {@code PrefixPhysicalNamingStrategy};
 * Flyway creates the same name from the {@code ${tablePrefix}} placeholder.
 * With the default prefix {@code bookcase_} the table is
 * {@code bookcase_BookcaseItemEntity}.</p>
 *
 * <p>Uses a composite primary key derived from the Bookcase's location and the item slot.</p>
 */
@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@IdClass(BookcaseItemEntity.BookcaseItemPK.class) // Specify the composite primary key class
public class BookcaseItemEntity {

    // --- Composite Primary Key Fields ---
    // These fields correspond to the fields in the BookcaseItemPK class

    @Id
    @ManyToOne(fetch = FetchType.LAZY) // LAZY fetch is usually preferred for ManyToOne
    @JoinColumns({ // Define the columns mapping to BookcaseEntity's EmbeddedId
        @JoinColumn(name = "world_uuid", referencedColumnName = "world_uuid"),
        @JoinColumn(name = "x", referencedColumnName = "x"),
        @JoinColumn(name = "y", referencedColumnName = "y"),
        @JoinColumn(name = "z", referencedColumnName = "z")
    })
    private BookcaseEntity bookcase; // Reference back to the owning bookcase

    @Id
    @Column(name = "slot", nullable = false)
    private int slot;

    // --- Other Fields ---

    @Lob // Large Object Binary type for storing item data - Restored for MySQL/standard compliance
    // Explicitly define the column type Hibernate should expect, matching the Flyway script
    @Column(name = "item_data", nullable = false, columnDefinition = "BLOB")
    private byte[] itemData; // Serialized ItemStack

    @CreationTimestamp
    @Column(name = "added_at", nullable = false, updatable = false)
    private Instant addedAt;

    // --- Composite Primary Key Class (nested or separate) ---
    @Data // Lombok for getters/setters/equals/hashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BookcaseItemPK implements Serializable {
        private static final long serialVersionUID = 1L; // Recommended for Serializable classes
        private BookcaseEntity bookcase;
        private int slot;
    }
} 