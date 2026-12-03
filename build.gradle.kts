plugins {
    // Si no lo encuentra, usa la misma versión de Loom que el meteor-addon-template
    id("fabric-loom") version "1.14-SNAPSHOT"
}

base {
    archivesName = properties["archives_base_name"] as String
}

group = properties["maven_group"] as String
version = properties["mod_version"] as String

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/") { name = "Fabric" }
    maven("https://maven.meteordev.org/releases") { name = "Meteor Releases" }
    maven("https://maven.meteordev.org/snapshots") { name = "Meteor Snapshots" }
}

dependencies {
    minecraft("com.mojang:minecraft:${properties["minecraft_version"]}")
    mappings("net.fabricmc:yarn:${properties["yarn_mappings"]}:v2")
    modImplementation("net.fabricmc:fabric-loader:${properties["loader_version"]}")

    // Meteor Client como dependencia de compilación
    modImplementation("meteordevelopment:meteor-client:${properties["meteor_version"]}")
}

tasks {
    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filesMatching("fabric.mod.json") {
            expand(props)
        }
    }

    withType<JavaCompile> {
        options.release = 21
        options.encoding = "UTF-8"
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
