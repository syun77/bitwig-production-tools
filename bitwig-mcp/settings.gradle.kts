plugins {
    id("com.mooltiverse.oss.nyx") version "3.1.3"
}

rootProject.name = "bitwig-mcp"

// Nyx configuration for semantic versioning and releases
configure<com.mooltiverse.oss.nyx.gradle.NyxExtension> {
    preset.set("extended")

    services {
        register("github") {
            type.set("GITHUB")
            options.set(mapOf(
                "AUTHENTICATION_TOKEN" to "{{#environmentVariable}}GITHUB_TOKEN{{/environmentVariable}}",
                "REPOSITORY_OWNER" to "March7-code",
                "REPOSITORY_NAME" to "Bitwig-mcp",
            ))
        }
    }

    releaseTypes {
        publicationServices.set(listOf("github"))
    }

    // Release assets to upload
    releaseAssets {
        register("bitwigMcpExtension") {
            fileName.set("BitwigMCP.bwextension")
            description.set("Bitwig MCP extension for version {{version}}")
            type.set("application/java-archive")
            path.set("build/extensions/BitwigMCP.bwextension")
        }
    }
}
