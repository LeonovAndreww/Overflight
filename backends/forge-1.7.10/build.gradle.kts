
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

// The simulation core is plain Java 8: pulled in as sources, as in the other backends.
sourceSets.main {
    java.srcDir(rootProject.file("../../overflight-core/src/main/java"))
    resources.srcDir(rootProject.file("../../common/resources"))
}

// The shared resources carry the Fabric mixin config, which this backend replaces with its own.
tasks.processResources {
    exclude("overflight.mixins.json")
}

// The screenshot hook is for CI's dev client only; never in the shipped jar.
tasks.jar {
    if (!project.hasProperty("keepDevShot")) {
        exclude("dev/overflight/forge17/DevAutoShot*.class")
    }
}

// The core's sources follow the project's tab style, not GTNH's, so the formatting check is off.
tasks.matching { it.name.startsWith("spotless") }.configureEach { enabled = false }
