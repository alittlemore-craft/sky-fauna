plugins {
  java
  id("net.neoforged.moddev") version "2.0.148"
  id("com.diffplug.spotless") version "8.11.0"
}

val modId = providers.gradleProperty("mod_id").get()
val minecraftVersion = providers.gradleProperty("minecraft_version").get()

version = providers.gradleProperty("mod_version").get()

group = providers.gradleProperty("mod_group").get()

base { archivesName = "$modId-neoforge-$minecraftVersion" }

java { toolchain.languageVersion = JavaLanguageVersion.of(21) }

repositories {
  mavenCentral()
  exclusiveContent {
    forRepository { maven("https://api.modrinth.com/maven") }
    filter { includeModule("maven.modrinth", "sable") }
  }
}

val sableApi =
  configurations.create("sableApi") {
    isCanBeConsumed = false
    isTransitive = false
  }
val sableLibraries = layout.buildDirectory.dir("sable-libraries")
val extractSableLibraries =
  tasks.register<Sync>("extractSableLibraries") {
    from(sableApi.map { zipTree(it) })
    include("META-INF/jarjar/sable-companion-common-1.21.1-1.6.0.jar")
    eachFile { path = name }
    includeEmptyDirs = false
    into(sableLibraries)
  }

dependencies {
  sableApi("maven.modrinth:sable:fg9dTRz9")
  compileOnly(files(sableApi))
  compileOnly(files(fileTree(sableLibraries) { include("*.jar") }).builtBy(extractSableLibraries))
}

neoForge {
  enable {
    version = providers.gradleProperty("neo_version").get()
    // The binary-patched API can produce different javac bridge methods on CI.
    isDisableRecompilation = false
  }
  runs {
    create("client") { client() }
    create("server") { server() }
  }
  mods { create(modId) { sourceSet(sourceSets.main.get()) } }
}

val metadata =
  listOf("minecraft_version", "neo_version", "mod_id", "mod_name", "mod_description", "mod_license")
    .associateWith { providers.gradleProperty(it).get().replace("\"", "\\\"") } +
    ("mod_version" to version.toString())

tasks.processResources {
  from("publishing/modrinth/icon.png") { rename { "logo.png" } }
  inputs.properties(metadata)
  filesMatching("META-INF/neoforge.mods.toml") { expand(metadata) }
}

spotless {
  java { googleJavaFormat("1.36.1") }
  kotlinGradle { ktfmt("0.65").googleStyle() }
}

tasks.withType<JavaCompile>().configureEach {
  options.release = 21
  options.encoding = "UTF-8"
  options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.jar {
  isPreserveFileTimestamps = false
  isReproducibleFileOrder = true
  from("LICENSE") { into("META-INF") }
}

val regression =
  sourceSets.create("regression") {
    compileClasspath += sourceSets.main.get().compileClasspath + sourceSets.main.get().output
    runtimeClasspath = output + compileClasspath
  }

val whaleAttachments =
  tasks.register<JavaExec>("whaleAttachments") {
    group = "verification"
    dependsOn(tasks.named(regression.classesTaskName))
    val minecraftResources =
      tasks
        .named<net.neoforged.nfrtgradle.CreateMinecraftArtifacts>("createMinecraftArtifacts")
        .flatMap { it.resourcesArtifact }
    classpath =
      files(tasks.jar) +
        regression.output +
        sourceSets.main.get().compileClasspath +
        files(minecraftResources)
    mainClass = "io.github.alittlemorecraft.sky_fauna.client.WhaleAttachmentTest"
    maxHeapSize = "256m"
  }

val whaleWalking =
  tasks.register<JavaExec>("whaleWalking") {
    group = "verification"
    dependsOn(tasks.named(regression.classesTaskName))
    classpath = regression.runtimeClasspath
    mainClass = "io.github.alittlemorecraft.sky_fauna.WhaleFootingTest"
    maxHeapSize = "128m"
  }

val whaleEscape =
  tasks.register<JavaExec>("whaleEscape") {
    group = "verification"
    dependsOn(tasks.named(regression.classesTaskName))
    classpath = regression.runtimeClasspath
    mainClass = "io.github.alittlemorecraft.sky_fauna.WhaleEscapeTest"
    maxHeapSize = "128m"
  }

val whaleHabitats =
  tasks.register<JavaExec>("whaleHabitats") {
    group = "verification"
    dependsOn(tasks.named(regression.classesTaskName))
    classpath = regression.runtimeClasspath
    mainClass = "io.github.alittlemorecraft.sky_fauna.WhaleHabitatTest"
    maxHeapSize = "128m"
  }

tasks.check { dependsOn(whaleAttachments, whaleWalking, whaleEscape, whaleHabitats) }
