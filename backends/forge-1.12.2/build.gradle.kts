import com.gtnewhorizons.retrofuturagradle.mcp.InjectTagsTask

plugins {
    id("java")
    id("com.gtnewhorizons.retrofuturagradle") version "2.0.6"
}

repositories {
    mavenCentral()
    maven {
        name = "CleanroomMC"
        url = uri("https://maven.cleanroommc.com")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
        vendor.set(JvmVendorSpec.AZUL)
    }
}

group = "dev.overflight"
version = "0.2.0"

minecraft {
    mcVersion.set("1.12.2")
    username.set("Developer")
    injectedTags.put("VERSION", version)
    // MixinBooter is a coremod; the development environment does not find it on its own.
    extraRunJvmArguments.add("-Dfml.coreMods.load=zone.rong.mixinbooter.MixinBooterPlugin")
}

tasks.injectTags.configure {
    outputClassName.set("dev.overflight.forge112.Tags")
}

sourceSets.main {
    java.srcDir(file("../../overflight-core/src/main/java"))
    resources.srcDir(file("../../common/resources"))
}

val mixinBooter = "zone.rong:mixinbooter:12.3"

dependencies {
    implementation(mixinBooter) { isTransitive = false }
    annotationProcessor(mixinBooter)
    // RetroFuturaGradle writes the refmap for the mixin config.
    modUtils.enableMixins(mixinBooter, "mixins.overflight.refmap.json")
}

tasks.processResources {
    exclude("overflight.mixins.json")
    inputs.property("version", project.version)
    filesMatching("mcmod.info") {
        expand("modVersion" to project.version)
    }
}

tasks.jar {
    manifest {
        attributes("MixinConfigs" to "mixins.overflight.json")
    }
    // Test hook: CI's dev client only; never in the shipped jar.
    if (!project.hasProperty("keepDevShot")) {
        exclude("dev/overflight/forge112/DevAutoShot*.class")
    }
}
