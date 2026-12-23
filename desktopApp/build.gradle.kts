import java.util.concurrent.TimeUnit
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** What the packages, the launcher and the settings footer all say. */
val appVersion: String = (providers.gradleProperty("violence.version").orNull
    ?: (rootProject.extra["violenceVersionName"] as? String))
    ?.removePrefix("v")
    ?.takeIf { it.isNotBlank() }
    ?: "1.0.0"

/** Which platform this build is *for*, which is the host unless told otherwise. */
val hostIsWindows = System.getProperty("os.name").contains("Windows", ignoreCase = true)
val hostIsLinux = System.getProperty("os.name").contains("Linux", ignoreCase = true)
val hostIsMac = System.getProperty("os.name").contains("Mac", ignoreCase = true)
val targetOs: String = (providers.gradleProperty("violence.target").orNull ?: when {
    hostIsWindows -> "windows"
    hostIsLinux -> "linux"
    hostIsMac -> "macos"
    else -> error("Violence desktop supports Linux, Windows, and macOS only")
}).lowercase()

val hostArch = System.getProperty("os.arch").lowercase()
val isArm64 = hostArch == "aarch64" || hostArch == "arm64"

// Windows installer metadata requires MAJOR.MINOR.BUILD even though the app's public version is
// intentionally displayed without a patch number (1.7 rather than 1.7.0).
// The build number is the desktop version code; it also keeps "-beta1" out of the numeric installer version.
val desktopVersionCode = (rootProject.extra.takeIf { it.has("violenceVersionCode") }?.get("violenceVersionCode") as? Int) ?: 40
val semverNumbers = Regex("""\d+(\.\d+)*""").find(appVersion)?.value ?: "1.0.0"
val versionParts = semverNumbers.split('.').filter { it.isNotEmpty() }
val majorPart = versionParts.getOrNull(0) ?: "0"
val minorPart = versionParts.getOrNull(1) ?: "9"
val nativePackageVersion = "$majorPart.$minorPart.$desktopVersionCode"

// FFmpeg decodes audio; see DesktopAudioDecoder.
val javacppVersion = "1.5.12"
val ffmpegVersion = "7.1.1-$javacppVersion"
val nativeClassifier = when (targetOs) {
    "windows" -> "windows-x86_64"
    "linux" -> "linux-x86_64"
    "macos" -> if (isArm64) "macosx-arm64" else "macosx-x86_64"
    else -> error("Violence desktop supports Linux, Windows, and macOS only")
}
private fun localProperty(name: String): String = rootProject.file("local.properties")
    .takeIf { it.isFile }
    ?.readLines()
    ?.firstOrNull { it.startsWith("$name=") }
    ?.substringAfter('=')
    ?.trim()
    ?.takeIf { it.isNotBlank() }
    ?: System.getenv(name).orEmpty().trim()

val desktopModuleIndexUrl = localProperty("MODULE_INDEX_URL")
val updateInfoUrl = localProperty("UPDATE_INFO_URL")

// Last.fm signs every request with these, so signing in from inside the app
// needs them at hand. Supplied locally and never committed, as on Android.
val listenTogetherServer = localProperty("JAM_BACKEND_URL")
    .ifBlank { localProperty("LISTEN_TOGETHER_SERVER") }
val lastfmApiKey = localProperty("LASTFM_API_KEY")
val lastfmSecret = localProperty("LASTFM_SECRET")

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

dependencies {
    // Already on the classpath through the NewPipe extractor.
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.google.zxing:core:3.5.3")

    implementation(project(":shared"))
    // Its own copy of the player and pages; the phone and TV keep :sharedUi.
    implementation(project(":desktopUi"))
    // BotGuard, for the PoTokens YouTube's web clients need: the phone runs it in an Android
    // WebView, the desktop in JavaFX's (WebKit). Per-platform jars carry the natives.
    val javafxClassifier = when (targetOs) {
        "windows" -> "win"
        "macos" -> if (isArm64) "mac-aarch64" else "mac"
        else -> "linux"
    }
    listOf("base", "graphics", "controls", "media", "web").forEach { module ->
        implementation("org.openjfx:javafx-$module:21.0.10:$javafxClassifier")
    }

    // The shared player loads artwork through Coil, as the phone does.
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")

    // Automix runs the same two models the Android build does.
    implementation("com.microsoft.onnxruntime:onnxruntime:1.29.0")

    // Decoding, resampling and demuxing for the audio engine.
    implementation("org.bytedeco:javacpp:$javacppVersion")
    implementation("org.bytedeco:javacpp:$javacppVersion:$nativeClassifier")
    implementation("org.bytedeco:ffmpeg:$ffmpegVersion")
    implementation("org.bytedeco:ffmpeg:$ffmpegVersion:$nativeClassifier")

    // The same backdrop blur the Android build uses for its floating bars.
    // On Windows, 1.7.2 keeps this Compose Desktop 1.10.3 app on the matching UI/text/animation
    // runtime. Preserve Linux's existing dependency graph exactly as it was.
    val desktopHazeVersion = if (targetOs == "windows") "1.7.2" else "1.7.3"
    implementation("dev.chrisbanes.haze:haze:$desktopHazeVersion")
    implementation("dev.chrisbanes.haze:haze-materials:$desktopHazeVersion")

    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.components.resources)
    implementation(compose.materialIconsExtended)
    // The Skiko runtime rides in on this, and Skiko is per-platform.
    implementation(
        when (targetOs) {
            "windows" -> compose.desktop.windows_x64
            "macos" -> if (isArm64) compose.desktop.macos_arm64 else compose.desktop.macos_x64
            else -> compose.desktop.linux_x64
        }
    )

    implementation("io.ktor:ktor-client-core:3.0.3")
    implementation("io.ktor:ktor-client-cio:3.0.3")
    implementation("io.ktor:ktor-client-content-negotiation:3.0.3")
    // Listen Together speaks over a WebSocket; the Discord gateway already uses the same engine.
    implementation("io.ktor:ktor-client-websockets:3.0.3")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.0.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.slf4j:slf4j-nop:2.0.16")

    // Browsers keep their cookies in SQLite, and importing a session from one is how this app signs
    // in — see DesktopBrowserCookies.
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
    // Chromium protects its Windows master key with DPAPI. JNA's platform helpers let the app
    // unwrap that key in the same Windows user session without invoking a shell or exposing it.
    implementation("net.java.dev.jna:jna-platform:5.19.1")

    // Linux desktop media controls use the standard session-bus MPRIS interfaces.
    implementation("com.github.hypfvieh:dbus-java-core:5.2.0")
    implementation("com.github.hypfvieh:dbus-java-transport-junixsocket:5.2.0")

    // Same URL deobfuscation helper used by Android's StreamResolver.
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")

    // JVM equivalent of Android's QuickJS module host.
    implementation("org.graalvm.polyglot:polyglot:24.1.2")
    implementation("org.graalvm.polyglot:js:24.1.2")
    implementation("org.graalvm.js:js-language:24.1.2")

    testImplementation(kotlin("test"))
}

tasks.withType<Test> {
    systemProperty("java.awt.headless", "true")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

/** Builds the Automix analyser from the same C++ the Android app compiles. */
// Per target, because both write the library under the same name and a Windows cross-build
// otherwise left a `.dll` where the next Linux run looked for its `.so`.
val analysisNativeDir = layout.buildDirectory.dir("native/$targetOs")

/** The tiny Windows frame bridge is independent of the optional analyser and SMTC libraries. */
val windowNativeDir = layout.buildDirectory.dir("native-window/$targetOs")

/** Rust audio DSP native library built from native/rust/violence_rust. */
val rustNativeDir = layout.buildDirectory.dir("native-rust/$targetOs")

/**
 * Whether this build is producing the analyser for a platform that is not the one running the
 * build.
 */
val crossBuildingForWindows = targetOs == "windows" && !hostIsWindows

/**
 * An executable's absolute path, from the PATH this build was invoked with.
 *
 * Resolved here rather than left to the child process. Gradle runs external
 * commands from the daemon, whose own PATH is whatever it was started with, so
 * a daemon reused from a shell that had no cmake cannot find the one the
 * current shell does — it fails with a bare "No such file or directory" while
 * `cmake --version` works fine in the terminal beside it.
 */
/**
 * Whether a tool on the PATH can actually be started.
 *
 * A PATH entry can be a wrapper script whose own interpreter is gone; it is a file, it is
 * executable, and it fails only at exec time — which surfaces as a build failure rather than as the
 * missing-tool path this build already handles.
 */
fun runs(tool: File): Boolean = runCatching {
    val process = ProcessBuilder(tool.absolutePath, "--version")
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    if (!process.waitFor(10, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        false
    } else {
        process.exitValue() == 0
    }
}.getOrDefault(false)

fun findOnPath(tool: String): File? {
    // Windows keeps the extension on the file and off the command line, so a bare name matches
    // nothing on disk: PATHEXT is the list a shell would have tried.
    val names = if (!hostIsWindows) {
        listOf(tool)
    } else {
        val extensions = System.getenv("PATHEXT").orEmpty()
            .ifBlank { ".COM;.EXE;.BAT;.CMD" }
            .split(';')
            .filter(String::isNotBlank)
        listOf(tool) + extensions.map { tool + it.lowercase() }
    }
    return System.getenv("PATH").orEmpty()
        .split(File.pathSeparator)
        .filter(String::isNotBlank)
        .flatMap { directory -> names.map { File(directory, it) } }
        // A PATHEXT match is executable by definition, and Windows' own canExecute is unreliable.
        .firstOrNull { it.isFile && (hostIsWindows || it.canExecute()) && runs(it) }
}

fun cmakeBinary(): String = findOnPath("cmake")?.absolutePath ?: "cmake"

val buildAnalysisNative by tasks.registering {
    val cmakeSource = project.file("native")
    val outputDir = analysisNativeDir.get().asFile
    val crossing = crossBuildingForWindows
    val crossUnsupported = (targetOs == "linux" && !hostIsLinux) || (targetOs == "macos" && !hostIsMac)
    val toolchain = project.file("native/mingw-w64.cmake")
    inputs.dir(rootProject.file("native/analyzer"))
    inputs.dir(rootProject.file("app/src/main/cpp/jni"))
    inputs.dir(project.file("native"))
    inputs.property("target", targetOs)
    outputs.dir(outputDir)
    onlyIf {
        if (crossUnsupported) {
            logger.lifecycle(
                "buildAnalysisNative: skipping cross-compile to $targetOs from non-matching host — " +
                    "building without the Automix analyser.",
            )
            return@onlyIf false
        }
        val cmake = findOnPath("cmake")
        if (cmake == null) {
            logger.lifecycle(
                "no usable cmake — building without the Automix analyser. If cmake is installed, " +
                    "a Gradle daemon started before it was on PATH may be in use: ./gradlew --stop",
            )
            return@onlyIf false
        }
        if (targetOs == "windows") {
            val compilerName = if (crossing) "x86_64-w64-mingw32-g++" else "g++"
            val compiler = findOnPath(compilerName) != null
            val ninja = findOnPath("ninja") != null
            if (!compiler || !ninja) {
                logger.lifecycle(
                    "$compilerName or Ninja not found — the Windows build will have no Automix analyser. " +
                        "Install a MinGW C++ compiler and Ninja, then rebuild.",
                )
                return@onlyIf false
            }
        } else {
            val hasCompiler = listOf("c++", "g++", "clang++").any { findOnPath(it) != null }
            if (!hasCompiler) {
                logger.lifecycle(
                    "no C++ compiler (c++, g++, clang++) found — the $targetOs build will have no Automix analyser.",
                )
                return@onlyIf false
            }
        }
        true
    }
    doLast {
        val javaHome = System.getProperty("java.home")
        val compiler = if (targetOs == "windows") {
            findOnPath(if (crossing) "x86_64-w64-mingw32-g++" else "g++")
                ?: error("the Windows C++ compiler disappeared while building the analyser")
        } else {
            null
        }
        val ninja = if (targetOs == "windows") {
            findOnPath("ninja") ?: error("Ninja disappeared while building the analyser")
        } else {
            null
        }
        providers.exec {
            commandLine(
                buildList {
                    addAll(listOf(cmakeBinary(), "-S", cmakeSource.absolutePath, "-B", outputDir.absolutePath))
                    if (targetOs == "windows") {
                        // The host may not have Visual Studio/nmake. Select the MinGW toolchain we
                        // checked above and discard any generator cached by an earlier configure.
                        addAll(
                            listOf(
                                "--fresh",
                                "-G", "Ninja",
                                "-DCMAKE_MAKE_PROGRAM=${ninja!!.absolutePath}",
                                "-DCMAKE_CXX_COMPILER=${compiler!!.absolutePath}",
                            ),
                        )
                    }
                    add("-DCMAKE_BUILD_TYPE=Release")
                    if (crossing) add("-DCMAKE_TOOLCHAIN_FILE=${toolchain.absolutePath}")
                },
            )
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
        providers.exec {
            commandLine(cmakeBinary(), "--build", outputDir.absolutePath, "--config", "Release", "-j", "4")
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
    }
}

/**
 * Builds the Win32/DWM frame bridge even when the much larger analyser build is skipped during a
 * desktop UI run. It is intentionally absent from Linux builds, whose window manager remains the
 * sole owner of decoration and behaviour.
 */
val buildWindowNative by tasks.registering {
    val cmakeSource = project.file("native/window")
    val outputDir = windowNativeDir.get().asFile
    val crossing = crossBuildingForWindows
    val toolchain = project.file("native/mingw-w64.cmake")
    inputs.dir(cmakeSource)
    inputs.property("target", targetOs)
    outputs.dir(outputDir)
    onlyIf {
        if (targetOs != "windows") return@onlyIf false
        val cmake = findOnPath("cmake")
        val compiler = findOnPath(if (crossing) "x86_64-w64-mingw32-g++" else "g++")
        val ninja = findOnPath("ninja")
        if (cmake == null || compiler == null || ninja == null) {
            logger.lifecycle(
                "cmake, Ninja, or a MinGW C++ compiler is unavailable — the Windows build will " +
                    "fall back to Compose's frameless window behaviour.",
            )
        }
        cmake != null && compiler != null && ninja != null
    }
    doLast {
        val javaHome = System.getProperty("java.home")
        val compiler = findOnPath(if (crossing) "x86_64-w64-mingw32-g++" else "g++")
            ?: error("MinGW C++ compiler disappeared while building the Windows frame")
        val ninja = findOnPath("ninja")
            ?: error("Ninja disappeared while building the Windows frame")
        providers.exec {
            commandLine(
                buildList {
                    addAll(
                        listOf(
                            cmakeBinary(),
                            "-S", cmakeSource.absolutePath,
                            "-B", outputDir.absolutePath,
                            "-G", "Ninja",
                            "-DCMAKE_MAKE_PROGRAM=${ninja.absolutePath}",
                            "-DCMAKE_CXX_COMPILER=${compiler.absolutePath}",
                            "-DCMAKE_BUILD_TYPE=Release",
                        ),
                    )
                    if (crossing) add("-DCMAKE_TOOLCHAIN_FILE=${toolchain.absolutePath}")
                },
            )
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
        providers.exec {
            commandLine(cmakeBinary(), "--build", outputDir.absolutePath, "-j", "4")
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
    }
}

/**
 * Compiles native/rust/violence_rust for the desktop target into build/native-rust/<targetOs>.
 * Falls back cleanly when cargo is absent so builds without a Rust toolchain still succeed
 * using the Kotlin reference DSP paths.
 */
val buildRustDesktop by tasks.registering {
    val crateDir = rootProject.file("native/rust/violence_rust")
    val outputDir = rustNativeDir.get().asFile
    val crossingTarget = (targetOs == "windows" && !hostIsWindows) ||
        (targetOs == "linux" && !hostIsLinux) ||
        (targetOs == "macos" && !hostIsMac)
    val libFileName = when (targetOs) {
        "windows" -> "violence_rust.dll"
        "macos" -> "libviolence_rust.dylib"
        else -> "libviolence_rust.so"
    }
    inputs.file(crateDir.resolve("Cargo.toml"))
    inputs.dir(crateDir.resolve("src"))
    inputs.property("target", targetOs)
    inputs.property("arch", hostArch)
    outputs.dir(outputDir)
    onlyIf {
        val cargo = findOnPath("cargo")
        if (cargo == null) {
            logger.lifecycle("buildRustDesktop: cargo not found — desktop will use Kotlin fallback DSP.")
            return@onlyIf false
        }
        if (crossingTarget) {
            logger.lifecycle("buildRustDesktop: skipping cross-compile to $targetOs — desktop will use Kotlin fallback DSP.")
            return@onlyIf false
        }
        true
    }
    doLast {
        val cargo = findOnPath("cargo") ?: error("cargo disappeared while building Rust audio DSP")
        providers.exec {
            workingDir(crateDir)
            commandLine(cargo.absolutePath, "build", "--release")
        }.result.get().assertNormalExitValue()
        val built = crateDir.resolve("target/release/$libFileName")
        check(built.isFile) { "buildRustDesktop: expected $built after cargo build --release" }
        outputDir.mkdirs()
        built.copyTo(File(outputDir, libFileName), overwrite = true)
    }
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(buildAnalysisNative, buildWindowNative, buildRustDesktop)
    from(analysisNativeDir) {
        include("*.so", "*.dll", "*.dylib")
        into("native")
    }
    from(windowNativeDir) {
        include("*.dll")
        into("native")
    }
    from(rustNativeDir) {
        include("*.so", "*.dll", "*.dylib")
        into("native")
    }
    // The Automix models, taken from the Android module rather than copied into this one.
    from(rootProject.file("app/src/main/assets")) {
        include("*.onnx")
        into("models")
    }
}

// Kotlin 2.4 no longer contributes this JVM target's compiler output to Gradle's plain `jar`
// task in this project. Compose's dev runner and the portable launcher both use that jar, so add
// the output explicitly instead of producing a resources-only application archive.
tasks.named<Jar>("jar") {
    val kotlinClasses = tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin")
    dependsOn(kotlinClasses)
    from(kotlinClasses.flatMap { it.destinationDirectory })
}

val composeMainClass = "com.music.violence.desktop.MainKt"

val desktopJvmArgs: List<String> = buildList {
    addAll(
        listOf(
            "-Xms32m",
            "-Xmx256m",
            "-XX:+UseG1GC",
            "-XX:G1PeriodicGCInterval=10000",
            "-XX:G1PeriodicGCSystemLoadThreshold=0",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=25",
            "-XX:MaxMetaspaceSize=112m",
            "-XX:ReservedCodeCacheSize=64m",
            "-XX:SoftRefLRUPolicyMSPerMB=25",
            "-XX:+UseStringDeduplication",
            "-Dviolence.version=$appVersion",
            "-Dviolence.version.code=$desktopVersionCode",
        ),
    )
    if (updateInfoUrl.isNotBlank()) add("-Dviolence.update.url=$updateInfoUrl")
    if (desktopModuleIndexUrl.isNotBlank()) add("-Dviolence.module.index=$desktopModuleIndexUrl")
    if (lastfmApiKey.isNotBlank() && lastfmSecret.isNotBlank()) {
        add("-Dviolence.lastfm.key=$lastfmApiKey")
        add("-Dviolence.lastfm.secret=$lastfmSecret")
    }
    if (listenTogetherServer.isNotBlank()) {
        add("-Dviolence.jam.server=$listenTogetherServer")
        add("-Dviolence.listentogether.server=$listenTogetherServer")
    }
}

/** A Windows build that can be assembled here, since an installer cannot be. */
val windowsPortableDir = layout.buildDirectory.dir("windows-portable")

val windowsPortableAssemble by tasks.registering {
    group = "distribution"
    description = "Lays out a Windows-runnable folder: application jars, Windows natives, launcher."
    dependsOn(tasks.named("jar"))
    val stage = windowsPortableDir.map { it.dir("Violence") }
    val appJar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    val runtime = configurations.named("runtimeClasspath")
    val version = appVersion
    val moduleIndex = desktopModuleIndexUrl
    val lastfmKey = lastfmApiKey
    val mainClass = composeMainClass
    val batJvmArgs = desktopJvmArgs
    // Declared, not implied.
    inputs.file(appJar)
    inputs.files(runtime)
    inputs.property("version", version)
    inputs.property("moduleIndex", moduleIndex)
    inputs.property("lastfm", lastfmKey.isNotBlank())
    inputs.property("jvmArgs", batJvmArgs)
    inputs.property("mainClass", mainClass)
    outputs.dir(stage)
    doLast {
        val target = stage.get().asFile
        val lib = File(target, "lib")
        lib.deleteRecursively()
        lib.mkdirs()

        // Named by coordinate rather than by file name.
        runtime.get().incoming.artifacts.artifacts.forEach { artifact ->
            val id = artifact.id.componentIdentifier
            val group = (id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier)?.group
            val name = if (group.isNullOrBlank()) artifact.file.name else "$group.${artifact.file.name}"
            artifact.file.copyTo(File(lib, name), overwrite = true)
        }
        appJar.get().asFile.copyTo(File(lib, "violence-app.jar"), overwrite = true)
        pruneForeignNativesFromJars(lib, target = "windows", arm64 = false)

        // `lib\*` rather than a spelled-out classpath: the wildcard is what keeps this working when
        // a dependency is added, and the JVM is what expands it.
        File(target, "Violence.bat").writeText(
            buildString {
                appendLine("@echo off")
                appendLine("setlocal")
                appendLine("rem Violence, portable. Needs a Java 21+ runtime on PATH or in JAVA_HOME.")
                appendLine("set \"HERE=%~dp0\"")
                appendLine("set \"RUNNER=java\"")
                appendLine("if defined JAVA_HOME set \"RUNNER=%JAVA_HOME%\\bin\\java\"")
                appendLine("\"%RUNNER%\" ${batJvmArgs.joinToString(" ")} -cp \"%HERE%lib\\*\" $mainClass %*")
                appendLine("endlocal")
            },
        )

        // What "it builds" is not the same as "it runs", and the difference is exactly what shipped
        // a broken archive.
        val jars = lib.listFiles { file: File -> file.name.endsWith(".jar") }.orEmpty()
        fun holds(entry: String) = jars.any { jar ->
            ZipFile(jar).use { zip -> zip.getEntry(entry) != null }
        }
        val problems = buildList {
            if (!holds("com/music/violence/desktop/MainKt.class")) {
                add("the Violence desktop entry point is missing")
            }
            if (!holds("androidx/compose/runtime/Composer.class")) {
                add("the Compose runtime is missing")
            }
            if (jars.none { it.name.contains("skiko-awt-runtime-windows") }) {
                add("the Windows Skiko renderer is missing")
            }
            if (jars.any { it.name.contains("skiko-awt-runtime-linux") }) {
                add("a Linux Skiko renderer is in a Windows archive")
            }
            if (!holds("org/bytedeco/ffmpeg/windows-x86_64/avformat.dll") &&
                jars.none { it.name.contains("ffmpeg") && it.name.contains("windows-x86_64") }
            ) {
                add("the Windows FFmpeg natives are missing")
            }
        }
        check(problems.isEmpty()) { "windowsPortable: " + problems.joinToString("; ") }

        val analyser = File(analysisNativeDir.get().asFile, "violence_analysis.dll").isFile
        logger.lifecycle(
            if (analyser) {
                "windowsPortable: verified — Compose runtime, Windows renderer, Windows FFmpeg, Automix analyser."
            } else {
                "windowsPortable: verified, but no violence_analysis.dll — Automix will not run in this archive. " +
                    "Rebuild with: nix-shell -p cmake pkgsCross.mingwW64.buildPackages.gcc"
            },
        )
    }
}

val windowsPortable by tasks.registering(Zip::class) {
    group = "distribution"
    description = "Zips the portable Windows folder for copying to a Windows machine."
    dependsOn(windowsPortableAssemble)
    from(windowsPortableDir)
    archiveFileName.set("Violence-$appVersion-windows-portable.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    doLast { logger.lifecycle("windowsPortable: ${archiveFile.get().asFile.absolutePath}") }
}

compose.desktop {
    application {
        javaHome = javaToolchains.launcherFor(java.toolchain).map {
            it.metadata.installationPath.asFile.absolutePath
        }.get()
        mainClass = composeMainClass
        jvmArgs(*desktopJvmArgs.toTypedArray())

        buildTypes.release.proguard {
            isEnabled.set(false)
            obfuscate.set(false)
            optimize.set(false)
            configurationFiles.from(project.file("packaging/proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(
                TargetFormat.Dmg,
                TargetFormat.Pkg,
                TargetFormat.Exe,
                TargetFormat.Msi,
                TargetFormat.Deb,
                TargetFormat.Rpm,
            )
            packageName = "Violence"
            packageVersion = nativePackageVersion
            description = if (targetOs == "windows") "Violence" else "Aesthetic YouTube Music client"
            vendor = "Yashaswa Chhatbar"
            copyright = "Copyright © 2026 Yashaswa Chhatbar"

            modules(
                "java.base",
                "java.desktop",
                "java.instrument",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "java.scripting",
                "java.sql",
                "java.xml",
                "jdk.crypto.ec",
                "jdk.dynalink",
                // JavaFX WebEngine returns JavaScript objects through netscape.javascript.JSObject.
                // Without this module the slim production runtime crashes in twkExecuteScript,
                // while development runs work because the full JDK already contains it.
                "jdk.jsobject",
                "jdk.localedata",
                "jdk.security.auth",
                "jdk.unsupported",
                "jdk.zipfs",
            )

            macOS {
                packageVersion = "1.0.$desktopVersionCode"
                iconFile.set(project.file("packaging/icons/AppIcon.icns"))
                bundleID = "com.yashaswahuh.violencemusic.desktop"
                appCategory = "public.app-category.music"
                dockName = "Violence"
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSRequiresAquaSystemAppearance</key>
                        <false/>
                    """.trimIndent()
                }
            }

            linux {
                iconFile.set(project.file("packaging/icons/AppIcon.png"))
                menuGroup = "Audio"
                appCategory = "AudioVideo;Audio;Player"
                debMaintainer = "Violence <yashaswahuh@users.noreply.github.com>"
                rpmLicenseType = "GPL-3.0"
            }

            windows {
                iconFile.set(project.file("packaging/icons/AppIcon.ico"))
                upgradeUuid = "ac94b47f-e765-4578-91a1-a5497a4c267c"
                menuGroup = "Violence"
                shortcut = true
                dirChooser = false
                perUserInstall = true
            }
        }
    }

}


fun pruneForeignNativesFromJars(
    jarDir: File,
    target: String = targetOs,
    arm64: Boolean = isArm64,
) {
    if (!jarDir.isDirectory) return
    val debugOrStaticPattern = Regex(""".*[/\\]dSYM[/\\].*|.*\.(a|srvpgm)$|.*\.dylib\.ya?ml$""")
    val unusedFfmpegPattern = Regex(
        """^org/bytedeco/ffmpeg/[^/]+/(?:lib)?(avfilter|jniavfilter|avdevice|jniavdevice|postproc|jnipostproc)(?:[.-]\d+)?\.(dll|so(?:\.\d+)*|dylib)$|^org/bytedeco/ffmpeg/[^/]+/(ffmpeg|ffprobe)(?:\.exe)?$""",
    )
    val windowsBinPattern = Regex(""".*\.(dll|exe)$""", RegexOption.IGNORE_CASE)
    val linuxBinPattern = Regex(""".*\.so(?:\.\d+)*$""")
    val macBinPattern = Regex(""".*\.(dylib|jnilib)$""")
    val unusedWinArchPattern = Regex(""".*(Windows/(aarch64|x86|armv7)/|win32-(aarch64|x86)/|aarch64-Windows10-clang/).*""")
    val nonLinuxOsPathPattern = Regex(
        """^.*[/\\](?:freebsd|openbsd|netbsd|sunos|aix|dragonfly|android|darwin|osx|mac|macos|macosx|win32|windows)[^/\\]*[/\\].*$""",
        RegexOption.IGNORE_CASE,
    )
    val linuxWrongArchPattern = if (arm64) {
        Regex(""".*(?:^|[/\\_-])(?:x86_64|x86-64|amd64|x64|i386|i686|ppc64|s390x|riscv64|loongarch64|mips|x86)(?:[/\\._-]|$).*""", RegexOption.IGNORE_CASE)
    } else {
        Regex(""".*(?:^|[/\\_-])(?:aarch64|arm64|armv7|armhf|armel|i386|i686|ppc64|s390x|riscv64|loongarch64|mips|x86(?![_-]?64))(?:[/\\._-]|$).*""", RegexOption.IGNORE_CASE)
    }
    val macWrongArchPattern = if (arm64) {
        Regex(""".*(?:osx-x86_64|darwin-x86-64|Mac/x86_64|x86_64-MacOSX).*""")
    } else {
        Regex(""".*(?:osx-arm64|darwin-aarch64|Mac/aarch64|aarch64-MacOSX).*""")
    }
    fun shouldDrop(name: String): Boolean {
        if (debugOrStaticPattern.matches(name)) return true
        if (unusedFfmpegPattern.matches(name)) return true
        return when (target) {
            "windows" -> {
                unusedWinArchPattern.matches(name) ||
                    ((linuxBinPattern.matches(name) || macBinPattern.matches(name)) &&
                        !name.contains("win", ignoreCase = true) &&
                        !name.contains("windows", ignoreCase = true))
            }
            "linux" -> {
                windowsBinPattern.matches(name) ||
                    macBinPattern.matches(name) ||
                    (linuxBinPattern.matches(name) &&
                        (nonLinuxOsPathPattern.matches(name) || linuxWrongArchPattern.matches(name)))
            }
            "macos" -> {
                windowsBinPattern.matches(name) ||
                    linuxBinPattern.matches(name) ||
                    (macBinPattern.matches(name) && macWrongArchPattern.matches(name))
            }
            else -> false
        }
    }
    val jarFiles = jarDir.listFiles { f: File -> f.extension == "jar" } ?: return
    for (jar in jarFiles) {
        val hasForeign = ZipFile(jar).use { zip: ZipFile ->
            zip.entries().asSequence().any { entry: ZipEntry -> shouldDrop(entry.name) }
        }
        if (hasForeign) {
            val tempFile = File(jar.parentFile, "${jar.name}.tmp")
            var removed = 0
            ZipFile(jar).use { zipIn: ZipFile ->
                ZipOutputStream(FileOutputStream(tempFile)).use { zipOut: ZipOutputStream ->
                    val entries = zipIn.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (shouldDrop(entry.name)) {
                            removed++
                            continue
                        }
                        val newEntry = ZipEntry(entry.name)
                        zipOut.putNextEntry(newEntry)
                        zipIn.getInputStream(entry).use { stream: InputStream ->
                            stream.copyTo(zipOut)
                        }
                        zipOut.closeEntry()
                    }
                }
            }
            if (removed > 0) {
                tempFile.copyTo(jar, overwrite = true)
            }
            tempFile.delete()
        }
    }
}

/**
 * Strips unreferenced icon classes from material-icons-extended-desktop-*.jar by scanning the
 * bytecode of all sibling JARs in [jarDir] for `androidx/compose/material/icons/...` references.
 */
fun pruneUnusedMaterialIcons(jarDir: File) {
    if (!jarDir.isDirectory) return
    val jarFiles = jarDir.listFiles { f: File -> f.extension == "jar" } ?: return
    val iconsJar = jarFiles.firstOrNull { it.name.startsWith("material-icons-extended") } ?: return
    val iconRefRegex = Regex("""androidx/compose/material/icons/[A-Za-z0-9_/$]+""")
    val referenced = HashSet<String>()
    for (jar in jarFiles) {
        if (jar == iconsJar) continue
        ZipFile(jar).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.name.endsWith(".class")) continue
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val text = String(bytes, Charsets.ISO_8859_1)
                for (m in iconRefRegex.findAll(text)) {
                    referenced.add(m.value)
                }
            }
        }
    }
    if (referenced.size < 10) {
        logger.lifecycle("pruneUnusedMaterialIcons: skipped (only ${referenced.size} icon references found)")
        return
    }
    val iconStyleDir = Regex("""^androidx/compose/material/icons/(filled|outlined|rounded|sharp|twotone|automirrored)/.+\.class$""")
    val beforeSize = iconsJar.length()
    val tempFile = File(iconsJar.parentFile, "${iconsJar.name}.tmp")
    var kept = 0
    var dropped = 0
    ZipFile(iconsJar).use { zipIn ->
        ZipOutputStream(FileOutputStream(tempFile)).use { zipOut ->
            val entries = zipIn.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                if (iconStyleDir.matches(name)) {
                    val internal = name.removeSuffix(".class")
                    val owner = internal.substringBefore('$')
                    if (internal !in referenced && owner !in referenced) {
                        dropped++
                        continue
                    }
                    kept++
                }
                val newEntry = ZipEntry(name)
                zipOut.putNextEntry(newEntry)
                zipIn.getInputStream(entry).use { it.copyTo(zipOut) }
                zipOut.closeEntry()
            }
        }
    }
    if (dropped > 0 && kept > 0) {
        tempFile.copyTo(iconsJar, overwrite = true)
        val savedMb = (beforeSize - iconsJar.length()) / (1024.0 * 1024.0)
        logger.lifecycle(
            "pruneUnusedMaterialIcons: kept $kept icon classes, stripped $dropped unused (saved ${"%.2f".format(savedMb)} MB)",
        )
    }
    tempFile.delete()
}

tasks.matching { it.name == "createDistributable" || it.name == "createReleaseDistributable" }.configureEach {
    val variant = if (name == "createReleaseDistributable") "main-release" else "main"
    val appSubDir = when (targetOs) {
        "windows" -> "Violence/app"
        "macos" -> "Violence.app/Contents/app"
        else -> "Violence/lib/app"
    }
    val appDirProvider = layout.buildDirectory.dir("compose/binaries/$variant/app/$appSubDir")
    doLast {
        val appDir = appDirProvider.get().asFile
        if (appDir.isDirectory) {
            logger.lifecycle("$name: stripping foreign non-$targetOs binaries and unused material icons...")
            pruneForeignNativesFromJars(appDir)
            pruneUnusedMaterialIcons(appDir)
        }
    }
}

val packageWindowsInstaller by tasks.registering {
    group = "distribution"
    description = "Builds the Inno Setup Windows installer using ISCC."
    dependsOn("createDistributable")
    doLast {
        val localAppData = System.getenv("LOCALAPPDATA") ?: ""
        val programFiles = System.getenv("ProgramFiles") ?: ""
        val programFilesX86 = System.getenv("ProgramFiles(x86)") ?: ""
        val isccCandidates = listOf(
            File(localAppData, "Programs/Inno Setup 6/ISCC.exe"),
            File(programFiles, "Inno Setup 6/ISCC.exe"),
            File(programFilesX86, "Inno Setup 6/ISCC.exe"),
        )
        val iscc = isccCandidates.firstOrNull { it.isFile }
            ?: findOnPath("ISCC")
            ?: error("Inno Setup compiler (ISCC.exe) not found on PATH or standard locations.")
        val issFile = project.file("packaging/windows/installer.iss")
        logger.lifecycle("Compiling Inno Setup installer with ${iscc.absolutePath}...")
        providers.exec {
            commandLine(iscc.absolutePath, "/DMyAppVersion=$appVersion", issFile.absolutePath)
        }.result.get().assertNormalExitValue()
        logger.lifecycle("Windows installer compiled successfully in desktopApp/dist/")
    }
}