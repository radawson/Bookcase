-- Bookcase: V1__Create_initial_tables.sql

-- Stores the main information about each bookcase block
CREATE TABLE ${tablePrefix}BookcaseEntity (
    -- Using Location components as primary key for simplicity, alternative is a UUID
    world_uuid VARCHAR(36) NOT NULL,
    x INT NOT NULL,
    y INT NOT NULL,
    z INT NOT NULL,
    
    owner_uuid VARCHAR(36) NULL, -- UUID of the player who owns the bookcase (NULL if public/unowned)
    is_private BOOLEAN NOT NULL DEFAULT FALSE, -- True if private, False if public
    
    -- Timestamps
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (world_uuid, x, y, z)
);

-- Stores the items within each bookcase
CREATE TABLE ${tablePrefix}BookcaseItemEntity (
    -- Foreign key referencing the bookcase location
    world_uuid VARCHAR(36) NOT NULL,
    x INT NOT NULL,
    y INT NOT NULL,
    z INT NOT NULL,
    
    slot INT NOT NULL, -- The inventory slot index (0-based)
    item_data BLOB NOT NULL, -- Serialized ItemStack data (e.g., using Bukkit's methods)
    
    -- Timestamps
    added_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    
    PRIMARY KEY (world_uuid, x, y, z, slot),
    FOREIGN KEY (world_uuid, x, y, z) REFERENCES ${tablePrefix}BookcaseEntity(world_uuid, x, y, z) ON DELETE CASCADE
);

-- Optional: Index on owner_uuid for faster lookups
-- CREATE INDEX idx_bookcase_owner ON ${tablePrefix}BookcaseEntity(owner_uuid);

-- Trigger to update 'updated_at' timestamp (Syntax varies between DBs, example for MySQL)
-- CREATE TRIGGER trigger_bookcase_updated_at
-- BEFORE UPDATE ON ${tablePrefix}BookcaseEntity
-- FOR EACH ROW
-- SET NEW.updated_at = CURRENT_TIMESTAMP;

-- SQLite doesn't support triggers modifying the updated row directly in this way easily.
-- Handling updated_at might need to be done in application code for cross-db compatibility. 