import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.Copy
import java.io.File

plugins {
    // Apply the Java plugin to add support for Java
    java
    id("com.gradleup.shadow") version "8.3.11"
}

group = "io.github.march7code"
// Version is defined in gradle.properties and can be overridden with -Pversion=...

repositories {
    mavenCentral()

    // Add the Bitwig Maven repository for the extension API
    maven {
        url = uri("https://maven.bitwig.com")
    }
}

dependencies {
    // Bitwig Extension API
    compileOnly("com.bitwig:extension-api:26")
    testImplementation("com.bitwig:extension-api:26")

    // MCP Java SDK
    // you can look up the documentation with tool context7
    // example implementation: https://modelcontextprotocol.io/sdk/java/mcp-server
    implementation(platform("io.modelcontextprotocol.sdk:mcp-bom:2.0.0"))
    implementation("io.modelcontextprotocol.sdk:mcp")
    implementation("jakarta.servlet:jakarta.servlet-api:6.0.0")
    implementation("org.xerial:sqlite-jdbc:3.49.1.0")

    // Jetty 11 for embedded server and servlet support (EE9)
    implementation("org.eclipse.jetty:jetty-server:11.0.20")
    implementation("org.eclipse.jetty:jetty-servlet:11.0.20")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testImplementation("org.mockito:mockito-core:5.15.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

}

java {
    // Configure Java 21 LTS
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:deprecation")
}

tasks.test {
    inputs.file("../vst/morph/controls.txt")
    inputs.files("../midi-copy/synthv/BitwigReceiver.lua", "../midi-copy/tests/tuning.lua")
    useJUnitPlatform()
}

// Configure the Shadow JAR (fat JAR with all dependencies)
tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    archiveFileName.set("bitwig-mcp-all-${project.version}.jar")
    manifest.inheritFrom(tasks.named<org.gradle.api.tasks.bundling.Jar>("jar").get().manifest)
    mergeServiceFiles() // Merge META-INF/services for SPI
    relocate("com.fasterxml.jackson", "io.github.march7code.bitwigmcp.shaded.com.fasterxml.jackson")
}

// Task to create the .bwextension file
tasks.register<Jar>("bwextension") {
    group = "build"
    description = "Creates the .bwextension file, a JAR with a proper manifest and all dependencies."

    dependsOn(tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar"))

    archiveFileName.set("BitwigMCP.bwextension")

    destinationDirectory.set(layout.buildDirectory.dir("extensions"))

    manifest {
        attributes(
            "Implementation-Title" to project.name,
            "Implementation-Version" to project.version.toString(),
            "Implementation-Vendor" to project.group.toString(),
            "Created-By" to "Gradle ${gradle.gradleVersion}",
        )
    }

    // Include all content from the shadowJar.
    // This makes BitwigMCP.bwextension effectively BE the shadow JAR,
    // but with the desired name and the manifest defined directly above.
    from(tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar").map { zipTree(it.archiveFile) })
}

val bitwigExtensionsDir = providers.gradleProperty("bitwigExtensionsDir")
    .orElse(providers.environmentVariable("BITWIG_EXTENSIONS_DIR"))
    .orElse(providers.provider {
        val candidates = buildList {
            System.getenv("OneDrive")?.let { oneDrive ->
                add(File(oneDrive, "Documents/Bitwig Studio/Extensions"))
                add(File(oneDrive, "文档/Bitwig Studio/Extensions"))
            }
            add(File(System.getProperty("user.home"), "Documents/Bitwig Studio/Extensions"))
        }
        candidates.firstOrNull { it.isDirectory }?.absolutePath
            ?: candidates.last().absolutePath
    })

tasks.register<Copy>("installDevExtension") {
    group = "deployment"
    description = "Builds and installs BitwigMCP.bwextension into the local Bitwig Studio Extensions directory."

    dependsOn(tasks.named("bwextension"))

    from(tasks.named<Jar>("bwextension").flatMap { it.archiveFile })
    into(bitwigExtensionsDir)

    doFirst {
        val destination = File(bitwigExtensionsDir.get())
        destination.mkdirs()
        logger.lifecycle("Installing Bitwig MCP extension to: ${destination.absolutePath}")
    }
}

// Make the build task also create the .bwextension file
tasks.named("build") {
    dependsOn("bwextension")
}

// Share the VST's parameter contract and FM LAB routing, including additive buses.
val phaz6Routing = tasks.register("phaz6Routing") {
    val source = file("../vst/phaz6/source/msfa/fm_core.cc")
    val output = layout.buildDirectory.file("generated/phaz6/routing.json")
    inputs.file(source)
    outputs.file(output)
    doLast {
        val rows = source.readText().substringAfter("FmCore::algorithms[32] = {")
            .substringBefore("};").lines().filter { it.contains("0x") }.map { line ->
                Regex("0x([0-9a-fA-F]+)").findAll(line.substringBefore("//"))
                    .map { it.groupValues[1].toInt(16) }.toList()
            }
        check(rows.size == 32 && rows.all { it.size == 6 })
        output.get().asFile.writeText(rows.toString())
    }
}
tasks.processResources {
    from(phaz6Routing) { into("phaz6") }
    from("../vst/phaz6/docs/mcp-parameters.json") { into("phaz6") }
    from("../vst/phaz6/assets/builtin_pgm.zip") { into("phaz6") }
}

val dens8Catalog = tasks.register<Exec>("dens8Catalog") {
    val generator = file("tools/build_dens8_catalog.py")
    val output = layout.buildDirectory.file("generated/dens8/catalog.json")
    inputs.files(generator, file("../vst/dens8/src/parameter/SynthParam.h"),
        file("../vst/dens8/src/parameter/ParameterList.h"))
    inputs.dir("../vst/dens8/assets/installer/Surge Synth Team/OB-Xf/Patches")
    outputs.file(output)
    commandLine("python3", generator, output.get().asFile)
}
tasks.processResources { from(dens8Catalog) { into("dens8") } }
