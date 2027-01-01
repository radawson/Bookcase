# Bookcase Plugin

A Paper plugin that allows players to use Bookshelf blocks as functional storage for books and other configurable readable items.

## Features

*   **Store Readable Items:** Store books (written, writable, enchanted), maps, paper, scrolls (if added via config), etc., inside bookshelf blocks.
*   **Chest-like GUI:** Interact with bookshelves using a standard 27-slot inventory GUI.
*   **Public/Private:** Create public bookcases accessible by anyone or private ones owned by a specific player.
*   **Permissions:** Control who can use, create public, create private, break, and administer bookcases.
*   **Configurable Items:** Define exactly which item `Material` types are allowed in bookcases via `config.yml`.
*   **Persistent Storage:** Uses a database (SQLite or MySQL) to store bookcase data, ensuring items persist across server restarts.
*   **Database Migrations:** Uses Flyway to automatically manage database schema updates.

## Installation

1.  Download the latest `Bookcase-x.y.z-all.jar` file from the [Releases page](https://github.com/radawson/Bookcase/releases).
2.  Place the downloaded JAR file into your server's `plugins` directory.
3.  Restart your Minecraft server.
4.  The plugin will generate its default configuration file (`config.yml`) and database file (if using SQLite) inside `plugins/Bookcase/`.
5.  Adjust the `config.yml` file as needed (especially database settings if using MySQL) and restart the server or use `/bookcase reload`.

## Usage

*   **Creating a Bookcase:** Sneak (shift) and right-click on a standard Bookshelf block.
    *   If you have `bookcase.create.public` permission (and not `bookcase.create.private`), a public bookcase is created.
    *   If you have `bookcase.create.private` permission (and not `bookcase.create.public`), a private bookcase owned by you is created.
    *   If you have both, it currently defaults to public (this might become configurable).
*   **Opening a Bookcase:** Right-click on a bookshelf block that has been converted into a bookcase.
*   **Private Bookcases:**
    *   Only the owner (the player who created it or assigned via `/bookcase setowner`) or players with `bookcase.admin` permission can add or remove items.
    *   Other players with `bookcase.use` permission can view the contents but cannot modify them.
*   **Breaking a Bookcase:**
    *   Only the owner or players with `bookcase.admin` can break a registered bookcase block.
    *   When broken (by an authorized player not in Creative mode), the contents of the bookcase will drop at the block's location.
    *   The database entry for the bookcase is removed.

## Commands

*   `/bookcase` or `/bc`: Base command.
    *   Permission: `bookcase.use` (required for all subcommands)
*   `/bookcase reload`: Reloads the `config.yml` file.
    *   Permission: `bookcase.admin`
*   `/bookcase info`: Displays the owner and privacy status of the targeted bookcase.
    *   Requires `bookcase.use` permission.
*   `/bookcase public`: Sets the targeted bookcase (must be looking at it) to public.
    *   Requires ownership or `bookcase.admin` permission.
*   `/bookcase private`: Sets the targeted bookcase to private, making the command user the owner.
    *   Requires ownership (if already private) or `bookcase.admin` permission.
*   `/bookcase setowner <player_name>`: Sets the owner of the targeted *private* bookcase.
    *   Permission: `bookcase.admin`
*   `/bookcase spy`: Opens the targeted bookcase inventory in read-only mode.
    *   Permission: `bookcase.admin`

## Permissions

*   `bookcase.use`: Allows opening and viewing public/private bookcases (if allowed by privacy). Base permission for commands.
    *   Default: `true`
*   `bookcase.create.public`: Allows creating public bookcases by shift-right-clicking bookshelves.
    *   Default: `true`
*   `bookcase.create.private`: Allows creating private bookcases by shift-right-clicking bookshelves.
    *   Default: `op`
*   `bookcase.admin`: Grants administrative access.
    *   Allows breaking any bookcase.
    *   Allows modifying privacy/owner of any bookcase.
    *   Allows using `/bookcase reload`, `/bookcase setowner`, `/bookcase spy`.
    *   Inherits all other `bookcase.*` permissions.
    *   Default: `op`
*   `bookcase.destroy.admin`: Allows breaking any bookcase, regardless of ownership.
    *   Does NOT grant other admin permissions.
    *   Default: `op`

## Configuration (`config.yml`)

See the `CONFIG.md` file for detailed information on configuration options.

Key sections:
*   `database`: Configure `type` (sqlite or mysql), `table-prefix` (default `bookcase_`), and connection details.
*   `bookcase.allowed-items`: List of Bukkit `Material` names allowed in bookcases.

## Database

*   Supports `sqlite` (default, file-based) and `mysql`.
*   Table names use the configurable `database.table-prefix` (default `bookcase_`) on both backends. The legacy key `database.prefix` is accepted as a deprecated alias.
*   Uses Flyway for automatic schema management. Migration scripts are located within the plugin JAR under `db/migration/common` and substitute `${tablePrefix}` so custom prefixes create matching tables.
*   Existing databases that already use the default `bookcase_` prefix keep their current tables. On upgrade, Flyway history is repaired only when a successful V1 row still has the known checksum from the original hardcoded script.
*   Hibernate, Flyway, and JDBC libraries are loaded at runtime from the `libraries` list in `plugin.yml`.

## Building from Source (Optional)

The project compiles with JDK 25. `settings.gradle.kts` includes the sibling checkout `../clockworx-data` as a composite build, so that library has to sit next to this repository.

1.  Clone both repositories side by side:
    ```bash
    git clone https://github.com/radawson/clockworx-data.git
    git clone https://github.com/radawson/Bookcase.git
    cd Bookcase
    ```
2.  Build the usable plugin JAR: `./gradlew shadowJar` (or `gradlew.bat shadowJar` on Windows).
3.  Install `build/libs/Bookcase-x.y.z-all.jar` into the server's `plugins` directory.

Pushes to `main` and `dev`, and pull requests targeting those branches, run the shared Minecraft plugin CI workflow (`.github/workflows/ci.yml`). That workflow checks out `clockworx-data` beside this repository, builds with Gradle on JDK 25, and uploads the produced jars as a workflow artifact. See `docs/BUILD.md` for the full build guide.

## License

This project is licensed under the [MIT License](LICENSE). (Assuming MIT - change if needed) 