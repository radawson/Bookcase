# Build Documentation

This document provides comprehensive instructions for building the Bookcase plugin from source.

## Table of Contents

- [Prerequisites](#prerequisites)
- [Project Overview](#project-overview)
- [Project Structure](#project-structure)
- [Build System](#build-system)
- [Building the Project](#building-the-project)
- [Build Output](#build-output)
- [Dependencies](#dependencies)
- [Version Management](#version-management)
- [Troubleshooting](#troubleshooting)
- [Advanced Build Options](#advanced-build-options)

## Prerequisites

Before building the project, ensure you have the following installed:

### Required Software

- **Java Development Kit (JDK) 25**
  - The project requires Java 25 as specified in `build.gradle.kts` (`JavaLanguageVersion.of(25)`)
  - Verify installation: `java -version`
  - Recommended: Eclipse Temurin 25

- **clockworx-data checkout**
  - `settings.gradle.kts` includes `../clockworx-data` as a composite build
  - Clone https://github.com/radawson/clockworx-data next to this repository before building

- **Gradle 9.2.1** (or later)
  - The project uses Gradle Wrapper, so Gradle is automatically downloaded
  - The wrapper version is specified in `gradle/wrapper/gradle-wrapper.properties`
  - Verify wrapper: `./gradlew -v` (Linux/Mac) or `gradlew.bat -v` (Windows)

### Optional Tools

- **Git** - For cloning the repository
- **IDE** - IntelliJ IDEA (recommended) or Eclipse with Gradle support

## Project Overview

**Bookcase** is a Minecraft Paper/Spigot plugin that allows players to use Bookshelf blocks as functional storage for books and other readable items.

- **Group ID:** `org.clockworx.bookcase`
- **Current Version:** See `gradle.properties` (currently `0.1.16`)
- **Target Minecraft Version:** Paper 26.1 (Paper API)
- **Build System:** Gradle with Kotlin DSL

## Project Structure

```
Bookcase/
├── build.gradle.kts          # Main build configuration
├── gradle.properties          # Project properties (version, etc.)
├── settings.gradle.kts        # Gradle settings
├── gradlew                    # Gradle wrapper (Unix)
├── gradlew.bat                # Gradle wrapper (Windows)
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
├── src/
│   └── main/
│       ├── java/              # Java source code
│       │   └── org/clockworx/bookcase/
│       └── resources/         # Resource files
│           ├── plugin.yml     # Plugin metadata
│           ├── config.yml     # Default plugin configuration
│           └── db/             # Database migration scripts
├── docs/                      # Documentation
│   ├── BUILD.md              # This file
│   └── CONFIG.md             # Configuration documentation
└── build/                     # Build output (generated)
    └── libs/                  # Compiled JAR files
```

## Build System

### Gradle Configuration

The project uses **Gradle 9.2.1** with **Kotlin DSL** for build configuration.

### Key Plugins

- **Java Plugin** - Standard Java compilation
- **Paperweight Userdev** (`2.0.0-beta.21`) - Paper development environment with Mojang mappings
- **Shadow Plugin** (`9.5.1`) - Creates the usable plugin JAR (classifier `-all`)

### Repositories

The build uses the following Maven repositories:

1. **Maven Central** - Standard Java libraries
2. **PaperMC Repository** - Paper API and development tools
   - URL: `https://repo.papermc.io/repository/maven-public/`
3. **JitPack** - Additional dependencies

## Building the Project

### Quick Start

1. **Clone this repository and the shared data library side by side:**
   ```bash
   git clone https://github.com/radawson/clockworx-data.git
   git clone https://github.com/radawson/Bookcase.git
   cd Bookcase
   ```
   The Bookcase directory and `clockworx-data` must be siblings. The build substitutes `org.clockworx:clockworx-data` with that included build.

2. **Build the usable plugin JAR:**
   ```bash
   # Linux/Mac
   ./gradlew shadowJar
   
   # Windows
   gradlew.bat shadowJar
   ```
   `shadowJar` produces the deployable JAR. The `build` task also runs `incrementPatchVersion`, which rewrites `gradle.properties` after a successful build.

3. **Find the output:**
   The plugin JAR to install is `build/libs/Bookcase-<version>-all.jar`

### Continuous Integration

`.github/workflows/ci.yml` calls the shared reusable workflow `radawson/.github/.github/workflows/minecraft-plugin-ci.yml@main`. It runs on pushes to `main` and `dev`, and on pull requests targeting those branches. The workflow uses Temurin JDK 25, checks out `clockworx-data` beside this repository, runs `./gradlew build -x :jar -x incrementPatchVersion`, verifies that the resolved Paper API version starts with `26.1`, and uploads the built jars as a workflow artifact. MySQL-backed tests skip when no MySQL server is listening on localhost:3306.

### Build Commands

#### Clean Build
Remove all build artifacts and rebuild from scratch:
```bash
./gradlew clean build
```

#### Build Only (No Clean)
Incremental build (faster):
```bash
./gradlew build
```

#### Build Without Daemon
Useful for CI/CD or when daemon issues occur:
```bash
./gradlew build --no-daemon
```

#### Shadow JAR Only
Build only the fat JAR with dependencies:
```bash
./gradlew shadowJar
```

#### Regular JAR Only
Build only the plugin JAR (without dependencies):
```bash
./gradlew jar
```

### Build Process

The build process performs the following steps:

1. **Configuration Phase**
   - Loads project properties from `gradle.properties`
   - Configures repositories and dependencies
   - Sets up Paper development environment

2. **Compilation Phase**
   - Compiles Java source files in `src/main/java/`
   - Processes annotations (Lombok)
   - Processes resources in `src/main/resources/`

3. **Resource Processing**
   - Expands version variables in `plugin.yml`
   - Copies database migration scripts
   - Includes LICENSE file

4. **Shadow JAR Creation**
   - Relocates dependencies to prevent conflicts:
     - `com.zaxxer.hikari` → `org.clockworx.bookcase.lib.hikari`
     - `org.hibernate` → `org.clockworx.bookcase.lib.hibernate`
     - `org.jboss.logging` → `org.clockworx.bookcase.lib.jboss.logging`
     - `jakarta.persistence` → `org.clockworx.bookcase.lib.jakarta.persistence`
     - `org.flywaydb` → `org.clockworx.bookcase.lib.flywaydb`
     - `ch.qos.logback` → `org.clockworx.bookcase.lib.logback`
     - `org.xerial.sqlite` → `org.clockworx.bookcase.lib.xerial.sqlite`
   - Merges service files for service provider loading
   - Creates fat JAR with classifier `-all`

5. **JAR Creation**
   - Adds manifest attributes:
     - Plugin name, version, description
     - Authors and website
     - Main class
     - Paper mappings namespace (`mojang`)
   - Includes LICENSE file
   - Depends on shadowJar task

6. **Version Increment**
   - Automatically increments patch version in `gradle.properties`
   - Runs after successful build

## Build Output

### Output Location

All build artifacts are located in the `build/` directory:

```
build/
├── classes/           # Compiled class files
├── resources/         # Processed resource files
├── libs/              # Final JAR files
│   ├── Bookcase-<version>.jar          # Regular JAR
│   └── Bookcase-<version>-all.jar      # Fat JAR with dependencies (USE THIS)
└── reports/           # Test and build reports
```

### Which JAR to Use

**Always use the `-all.jar` file** for deployment. This JAR contains all required dependencies (Hibernate, Flyway, HikariCP, etc.) relocated to prevent conflicts with other plugins.

The regular JAR (`Bookcase-<version>.jar`) does not include dependencies and will not work on a server without manually adding all dependencies to the classpath.

## Dependencies

### Core Dependencies

#### Paper API
- **Paper Development Bundle:** `1.21.11-R0.1-SNAPSHOT`
  - Provides Paper API and development server
  - Uses Mojang mappings for production builds

#### Database
- **Hibernate Core:** `6.6.13.Final` - ORM framework
- **Hibernate Community Dialects:** `6.6.13.Final` - Database dialect support
- **Flyway Core:** `11.7.2` - Database migration tool
- **Flyway MySQL:** `11.7.2` - MySQL migration support
- **HikariCP:** `6.3.0` - Connection pooling
- **Hibernate HikariCP:** `6.6.13.Final` - Hibernate-HikariCP integration

#### Database Drivers
- **MySQL Connector:** `8.0.33`
- **SQLite JDBC:** `3.49.1.0`
- **PostgreSQL:** `42.7.5`

#### Jakarta Persistence
- **Jakarta Persistence API:** `3.1.0`

#### Logging
- **JBoss Logging:** `3.5.3.Final`
- **JBoss Logging Annotations:** `2.2.1.Final`
- **Logback Classic:** `1.5.6` - SLF4J implementation

#### Development Tools
- **Lombok:** `1.18.34` (compileOnly) - Code generation

### Dependency Relocation

All third-party dependencies are relocated (shaded) into the `org.clockworx.bookcase.lib.*` package namespace to prevent conflicts with other plugins or server libraries.

**Important:** The `org.sqlite` package is **not** relocated to preserve JNI (native library) functionality.

## Version Management

### Version Format

Versions follow the `MAJOR.MINOR.PATCH` format (e.g., `0.1.8`).

### Automatic Version Increment

The build automatically increments the **patch version** after a successful build. This happens in the `incrementPatchVersion` task, which:

1. Reads the current version from `gradle.properties`
2. Increments the patch number
3. Writes the new version back to `gradle.properties`

**Example:**
- Before build: `version=0.1.8`
- After build: `version=0.1.9`

### Manual Version Management

To manually set the version, edit `gradle.properties`:

```properties
version=1.0.0
```

The version is used in:
- JAR manifest
- `plugin.yml` (via resource expansion)
- Output JAR filename

## Troubleshooting

### Common Build Errors

#### 1. Java Version Mismatch

**Error:** `error: source release X requires target release X`

**Solution:** Ensure JDK 25 is installed and being used:
```bash
java -version  # Should show version 25.x.x
export JAVA_HOME=/path/to/jdk25  # Set if needed
```

#### 2. Gradle Wrapper Issues

**Error:** `Could not find or load main class org.gradle.wrapper.GradleWrapperMain`

**Solution:** The wrapper JAR may be missing. Re-download it:
```bash
curl -L -o gradle/wrapper/gradle-wrapper.jar \
  https://raw.githubusercontent.com/gradle/gradle/v9.2.1/gradle/wrapper/gradle-wrapper.jar
```

#### 3. Paperweight Version Incompatibility

**Error:** `data version 'X' is not supported`

**Solution:** Update `paperweight-userdev` plugin version in `build.gradle.kts`:
```kotlin
id("io.papermc.paperweight.userdev") version "2.0.0-beta.19"
```

Check [PaperMC documentation](https://docs.papermc.io/paper/dev/userdev/) for the latest compatible version.

#### 4. Dependency Resolution Failures

**Error:** `Could not resolve all dependencies`

**Solution:**
- Check internet connection
- Verify repository URLs in `build.gradle.kts`
- Try: `./gradlew build --refresh-dependencies`

#### 5. Out of Memory Errors

**Error:** `java.lang.OutOfMemoryError: Java heap space`

**Solution:** Increase Gradle memory:
```bash
export GRADLE_OPTS="-Xmx2g -Xms1g"
./gradlew build
```

Or create/edit `gradle.properties`:
```properties
org.gradle.jvmargs=-Xmx2g -Xms1g
```

#### 6. Shadow JAR Relocation Issues

**Error:** ClassNotFoundException for relocated packages

**Solution:** Verify relocation patterns in `build.gradle.kts` match actual package names. Check that service files are being merged with `mergeServiceFiles()`.

### Build Performance

#### Enable Gradle Daemon

The Gradle daemon speeds up builds by keeping a JVM process running:

```bash
# Already enabled by default, but verify:
./gradlew --status
```

#### Use Build Cache

Enable build caching for faster incremental builds:

```bash
./gradlew build --build-cache
```

#### Parallel Execution

Gradle can build multiple projects in parallel (if you have multiple modules):

```bash
./gradlew build --parallel
```

## Advanced Build Options

### Build Variants

#### Development Build
Standard build with Paper development bundle:
```bash
./gradlew build
```

#### Production Build
Build with production Mojang mappings (already configured):
```bash
./gradlew build
# Reobfuscation is configured in build.gradle.kts
```

### Custom Build Properties

Create `gradle.properties` in your home directory (`~/.gradle/gradle.properties`) for global settings:

```properties
# Increase memory
org.gradle.jvmargs=-Xmx4g -Xms2g

# Enable parallel execution
org.gradle.parallel=true

# Enable build cache
org.gradle.caching=true
```

### Debugging Builds

#### Verbose Output
```bash
./gradlew build --info
```

#### Debug Mode
```bash
./gradlew build --debug
```

#### Stack Traces
```bash
./gradlew build --stacktrace
```

### Testing

Run tests (when test dependencies are added):
```bash
./gradlew test
```

View test reports:
```bash
# Reports are in build/reports/tests/
open build/reports/tests/test/index.html  # Mac
xdg-open build/reports/tests/test/index.html  # Linux
```

## Additional Resources

- [Gradle User Guide](https://docs.gradle.org/current/userguide/userguide.html)
- [PaperMC Documentation](https://docs.papermc.io/paper/dev/project-setup/)
- [Shadow Plugin Documentation](https://github.com/johnrengelman/shadow)
- [Paperweight Userdev Documentation](https://github.com/PaperMC/paperweight)

## Build Checklist

Before committing or releasing:

- [ ] Build completes without errors
- [ ] All tests pass (when implemented)
- [ ] Output JAR is in `build/libs/Bookcase-<version>-all.jar`
- [ ] JAR can be loaded on a Paper server
- [ ] Version is correctly set in `gradle.properties`
- [ ] `plugin.yml` has correct version (expanded from properties)
- [ ] LICENSE file is included in JAR
- [ ] Manifest attributes are correct

---

**Last Updated:** 2026-12-14  
**Gradle Version:** 9.2.1  
**Java Version:** 25  
**Paper Version:** 26.1.2.build.74-stable

