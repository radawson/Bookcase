import java.util.Properties
import java.io.FileInputStream
import java.io.FileOutputStream 

plugins {
    id("java")
    id("com.gradleup.shadow") version "9.5.1"
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21"
}

group = "org.clockworx.bookcase"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://jitpack.io")
}

dependencies {
    paperweight.paperDevBundle("26.1.2.build.74-stable")
    
    // Shared Clockworx data layer. Its own classes are bundled; its heavy Maven deps
    // (Hibernate/Flyway/HikariCP/JDBC) are NOT shaded (isTransitive=false) -- they are loaded
    // at runtime by Paper's library-loader (the `libraries:` node in plugin.yml). Removes the
    // per-plugin relocation + service-file merge and shrinks the jar from ~35 MB to a few hundred KB.
    implementation("org.clockworx:clockworx-data:0.1.0-SNAPSHOT") { isTransitive = false }

    // DB stack -- compile-only: compiled against, but provided at runtime by the library-loader,
    // not bundled. Keep in sync with clockworx-data's api() deps and plugin.yml `libraries:`.
    compileOnly("org.hibernate:hibernate-core:6.6.40.Final")
    compileOnly("org.hibernate:hibernate-community-dialects:6.6.40.Final")
    compileOnly("org.hibernate.orm:hibernate-hikaricp:6.6.40.Final")
    compileOnly("jakarta.persistence:jakarta.persistence-api:3.1.0")
    compileOnly("org.flywaydb:flyway-core:12.10.0")
    compileOnly("org.flywaydb:flyway-mysql:12.10.0")
    compileOnly("com.zaxxer:HikariCP:7.1.0")
    compileOnly("org.jboss.logging:jboss-logging:3.6.1.Final")
    compileOnly("org.xerial:sqlite-jdbc:3.53.2.0")
    compileOnly("com.mysql:mysql-connector-j:9.1.0")
    compileOnly("org.postgresql:postgresql:42.7.11")

    // Use Logback for SLF4J implementation compatible with Paper
    implementation("ch.qos.logback:logback-classic:1.5.37") 
    // implementation("org.slf4j:slf4j-api:2.0.9") // Provided by Paper/Logback
    
    // Lombok (for boilerplate code reduction)
    compileOnly("org.projectlombok:lombok:1.18.46")
    annotationProcessor("org.projectlombok:lombok:1.18.46")
    
    // Unit and migration tests. The plugin keeps the DB stack compile-only
    // because Paper loads it at runtime, so tests declare the same libraries.
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.hibernate:hibernate-core:6.6.40.Final")
    testImplementation("org.hibernate:hibernate-community-dialects:6.6.40.Final")
    testImplementation("org.hibernate.orm:hibernate-hikaricp:6.6.40.Final")
    testImplementation("jakarta.persistence:jakarta.persistence-api:3.1.0")
    testImplementation("org.flywaydb:flyway-core:12.10.0")
    testImplementation("org.flywaydb:flyway-mysql:12.10.0")
    testImplementation("com.zaxxer:HikariCP:7.1.0")
    testImplementation("org.jboss.logging:jboss-logging:3.6.1.Final")
    testImplementation("org.xerial:sqlite-jdbc:3.53.2.0")
    testImplementation("com.mysql:mysql-connector-j:9.1.0")
    testImplementation("org.slf4j:slf4j-simple:2.0.17")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

// Store version at configuration time
val projectVersion = version.toString()

// Version is automatically loaded from gradle.properties by default in recent Gradle versions
// You can access it via project.version or just 'version'
println("Initial project version from properties: $version")

// Set the project version explicitly if needed elsewhere
project.version = version.toString() 

// Task to increment the patch version in gradle.properties
// Refactored to declare inputs/outputs for configuration cache compatibility
abstract class IncrementPatchVersionTask : DefaultTask() {

    // @get:InputFile // Removed - Declaring as OutputFile is sufficient for modification
    @get:OutputFile // Declaring it as the output
    abstract val propertiesFile: RegularFileProperty

    @TaskAction
    fun execute() {
        val propsFile = propertiesFile.get().asFile
        if (!propsFile.exists()) {
            throw GradleException("gradle.properties file not found at: ${propsFile.path}")
        }

        val props = Properties()
        propsFile.reader(Charsets.UTF_8).use { reader ->
            props.load(reader)
        }

        val currentVersion = props.getProperty("version")
        if (currentVersion == null) {
            throw GradleException("Could not find 'version' property in ${propsFile.path}")
        }
        logger.quiet("Current version from file: $currentVersion")

        val versionRegex = """^(\d+)\.(\d+)\.(\d+)(.*)$""".toRegex()
        val matchResult = versionRegex.find(currentVersion)
            ?: throw GradleException("Version '$currentVersion' does not match expected Major.Minor.Patch format.")

        val (majorStr, minorStr, patchStr, suffix) = matchResult.destructured
        var patch = patchStr.toInt()
        patch++

        val newVersion = "${majorStr}.${minorStr}.$patch$suffix"
        logger.quiet("Incremented version to: $newVersion")

        props.setProperty("version", newVersion)
        propsFile.writer(Charsets.UTF_8).use { writer ->
            props.store(writer, null)
        }
    }
}

// Register the task using the custom task class
val incrementPatchVersion = tasks.register<IncrementPatchVersionTask>("incrementPatchVersion") {
    propertiesFile.set(project.layout.projectDirectory.file("gradle.properties"))
    // Ensure this task only runs if the properties file exists
    onlyIf { propertiesFile.get().asFile.exists() }
    // Ensure this task always runs, as it modifies its output in place
    outputs.upToDateWhen { false }
}

tasks {
    // Configure shadowJar - critical for proper relocation
    shadowJar {
        enableAutoRelocation = false
        archiveClassifier.set("all")
        // Flyway/Hibernate discover plugins via META-INF/services files; the default EXCLUDE strategy
        // drops duplicate service paths before mergeServiceFiles() combines them, leaving Flyway's
        // PluginRegister empty -> NPE. INCLUDE lets the merge see them all.
        duplicatesStrategy = DuplicatesStrategy.INCLUDE

        // Add mappings namespace to shadowJar manifest as well
        manifest {
            attributes("paperweight-mappings-namespace" to "mojang")
        }

        // The DB stack (Hibernate/Flyway/HikariCP/JDBC) is loaded at runtime via Paper's
        // library-loader (the `libraries:` node in plugin.yml), so it is neither bundled nor
        // relocated here. Only the plugin's own bundled Logback is relocated.
        relocate("ch.qos.logback", "org.clockworx.bookcase.lib.logback")

        // Merge service files - critical for service provider loading
        mergeServiceFiles()
    }

    // Configure jar task
    jar {
        manifest {
            attributes(
                "Name" to "Bookcase",
                "Version" to provider { project.version.toString() },
                "Description" to "Stores books and other readable items in bookcases.", 
                "Authors" to "ClockWorX", 
                "Website" to "https://github.com/radawson/Bookcase",
                "Main" to "org.clockworx.bookcase.BookcasePlugin",
                // Tell Paper that this plugin uses Mojang mappings (required for 1.20.5+)
                "paperweight-mappings-namespace" to "mojang"
            )
        }
        from("LICENSE") {
            rename { "${it}_bookcase" }
        }
        dependsOn("shadowJar")
    }

    clean {
        delete(layout.buildDirectory)
    }
    
    // Configure test task
    test {
        useJUnitPlatform()
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            showCauses = true
            showStackTraces = true
        }
    }
    
    // Process resources
    processResources {
        filesMatching(listOf("plugin.yml", "config.yml", "languages/**")) {
            expand(
                "version" to version
            )
        }
    }
}

// Paper 1.20.5+ runs on Mojang mappings natively; no reobfuscation step is needed.
// The Mojang-mapped shadowJar (-all.jar) is the production artifact.
tasks.assemble {
    dependsOn(tasks.shadowJar)
}

// Ensure the 'build' task runs the increment task AFTER finishing
tasks.build {
    finalizedBy(incrementPatchVersion)
}
