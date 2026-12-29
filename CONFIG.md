# Bookcase Configuration (`config.yml`)

This file contains the configuration options for the Bookcase plugin.

```yaml
# Configuration file for Bookcase v${version}

# Database settings
database:
  # Type of database to use.
  # Options: sqlite, mysql
  # Default: sqlite
  type: sqlite

  # Prefix applied to every Bookcase table, including the Flyway history table.
  # Use this when several plugins share one MySQL database.
  # Default: bookcase_
  # Canonical key: database.table-prefix
  # Legacy alias (deprecated): database.prefix
  table-prefix: bookcase_
  
  # Settings for MySQL (ignored if type is sqlite)
  mysql:
    host: localhost
    port: 3306
    database: bookcase
    username: user
    password: password
    # Connection pool settings (HikariCP)
    # These control how the plugin manages connections to your MySQL server.
    # Adjust these based on your server resources and expected load.
    pool-settings:
      # Maximum number of connections the plugin will keep open to the database.
      maximum-pool-size: 10 
      # Minimum number of idle connections to keep ready.
      minimum-idle: 5
      # Maximum time (milliseconds) the plugin will wait for a connection from the pool.
      connection-timeout: 30000 # (30 seconds)
      # Maximum time (milliseconds) a connection can sit idle before being potentially closed.
      idle-timeout: 600000 # (10 minutes)
      # Maximum lifetime (milliseconds) of a connection before it's retired (prevents stale connections).
      max-lifetime: 1800000 # (30 minutes)
      
  # Settings for SQLite (ignored if type is mysql)
  sqlite:
    # File path for the SQLite database, relative to the plugin's data folder (`plugins/Bookcase/`).
    # Default: bookcase.db
    file: bookcase.db

# Bookcase settings
bookcase:
  # List of item Material names that are allowed to be stored in bookcases.
  # Items not in this list cannot be placed into a bookcase inventory.
  # See https://jd.papermc.io/paper/org/bukkit/Material.html for valid names.
  # Names are case-insensitive.
  allowed-items:
    - BOOK
    - WRITTEN_BOOK
    - WRITABLE_BOOK
    - KNOWLEDGE_BOOK
    - ENCHANTED_BOOK
    - MAP
    - FILLED_MAP
    - PAPER
    - NAME_TAG # Example of adding another item
```

## Section Explanations

### `database`

*   **`type`**: Specifies which database system to use.
    *   `sqlite`: Uses a simple file-based database (`bookcase.db` by default) stored within the plugin's folder. Good for smaller servers or easy setup.
    *   `mysql`: Uses an external MySQL database server. Recommended for larger servers or if you already have a MySQL server running.
*   **`table-prefix`**: Prefix applied to every Bookcase table name, including `BookcaseEntity`, `BookcaseItemEntity`, and the Flyway schema history table. The default is `bookcase_`. Existing databases that already use this default keep their current table names. Set a different prefix only for a new database, or after migrating existing tables to the new names. The older key `database.prefix` is still accepted as a deprecated alias when `database.table-prefix` is absent from the on-disk file; Paper's packaged defaults do not count as setting the canonical key. If both keys are present in the file, `database.table-prefix` wins.
*   **`mysql`**: Contains connection details required only if `type` is set to `mysql`.
    *   `host`: The hostname or IP address of your MySQL server.
    *   `port`: The port your MySQL server is running on (default is `3306`).
    *   `database`: The name of the database to use on the MySQL server.
    *   `username`: The username for connecting to the database.
    *   `password`: The password for the specified username.
    *   `pool-settings`: Advanced settings for the HikariCP connection pool to optimize database connections. The defaults are generally reasonable, but can be tuned for performance.
*   **`sqlite`**: Contains settings required only if `type` is set to `sqlite`.
    *   `file`: The name of the database file. It will be created in the `plugins/Bookcase/` directory.

### `bookcase`

*   **`allowed-items`**: A list of strings, where each string must be a valid Bukkit [Material](https://jd.papermc.io/paper/org/bukkit/Material.html) name. Only items matching these material types can be placed into bookcases. Add or remove items from this list to customize what can be stored. 