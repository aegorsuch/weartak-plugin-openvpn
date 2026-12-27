import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipFile
import org.gradle.BuildAdapter
import org.gradle.BuildResult

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseSigningVariableNames = listOf(
    "WEARTAK_RELEASE_KEYSTORE_B64",
    "RELEASE_STORE_PASSWORD",
    "RELEASE_KEY_ALIAS",
    "RELEASE_KEY_PASSWORD",
)
val releaseSigningVariables = releaseSigningVariableNames.associateWith {
    providers.environmentVariable(it)
}
val presentReleaseSigningVariables = releaseSigningVariables.filterValues { it.isPresent }
if (presentReleaseSigningVariables.isNotEmpty() &&
    presentReleaseSigningVariables.size != releaseSigningVariableNames.size
) {
    throw GradleException("Incomplete release signing inputs; configure all required CI variables.")
}
val releaseSigningConfigured = presentReleaseSigningVariables.size == releaseSigningVariableNames.size
val releaseBuildRequested = gradle.startParameter.taskNames.any {
    it.substringAfterLast(':') in setOf(
        "assembleRelease",
        "packageRelease",
        "bundleRelease",
        "installRelease",
        "verifyReleaseSigning",
        "assemble",
        "build",
    )
}
val releaseVerificationRequested = gradle.startParameter.taskNames.any {
    it.substringAfterLast(':') == "verifyReleaseSigning"
}
if (providers.environmentVariable("CI").isPresent && releaseBuildRequested) {
    if (!releaseSigningConfigured) {
        throw GradleException("Release signing inputs are required for CI release builds.")
    }
    if (!releaseVerificationRequested) {
        throw GradleException("CI release builds must request verifyReleaseSigning.")
    }
}

val devSigningVariableNames = listOf(
    "WEARTAK_DEV_KEYSTORE",
    "WEARTAK_DEV_STORE_PASSWORD",
    "WEARTAK_DEV_KEY_ALIAS",
    "WEARTAK_DEV_KEY_PASSWORD",
)
val devSigningVariables = devSigningVariableNames.associateWith {
    providers.environmentVariable(it)
}
val presentDevSigningVariables = devSigningVariables.filterValues { it.isPresent }
if (presentDevSigningVariables.isNotEmpty() &&
    presentDevSigningVariables.size != devSigningVariableNames.size
) {
    throw GradleException("Incomplete local Dev signing inputs.")
}
val devSigningConfigured = presentDevSigningVariables.size == devSigningVariableNames.size
val devBuildRequested = gradle.startParameter.taskNames.any {
    it.substringAfterLast(':') in setOf(
        "assemble",
        "assembleDev",
        "build",
        "bundle",
        "packageDev",
        "bundleDev",
        "installDev",
        "verifyDevSigning",
    )
}
if (devBuildRequested) {
    if (providers.environmentVariable("CI").isPresent) {
        throw GradleException("WearTAK Dev builds must use the locally protected Dev signing key.")
    }
    if (!devSigningConfigured) {
        throw GradleException("Load the local WearTAK Dev signing config before building the Dev variant.")
    }
    val keystore = file(devSigningVariables.getValue("WEARTAK_DEV_KEYSTORE").get())
    if (!keystore.isAbsolute || !keystore.isFile) {
        throw GradleException("WEARTAK_DEV_KEYSTORE must point to an existing absolute path.")
    }
}

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

// Combined WearTAK plugin SDK pinned by wearos-tak-civ ci/plugin-sdk.json at the commit in
// ci/prepare_pinned_plugin_sdk.sh. The AAR is platform-specific, so both verified hashes are accepted.
val sdkPath = providers.gradleProperty("weartakPluginSdkAar").orNull
    ?: throw GradleException("Set -PweartakPluginSdkAar to the verified combined WearTAK SDK AAR.")
val sdkFile = file(sdkPath)
if (!File(sdkPath).isAbsolute || !sdkFile.isFile) {
    throw GradleException("weartakPluginSdkAar must be an absolute path to an existing file.")
}
val approvedSdkHashes = setOf(
    "409f2e556c0858247ca80601d7789c8c2450b40988527786daecf7cc46325d99",
    "929c115fb5ce6aef5dbb924bfce6ed7ee98c82c5c74f0c2fca9d000b37143f8d",
)
if (sha256(sdkFile) !in approvedSdkHashes) {
    throw GradleException("WearTAK SDK AAR does not match the pinned combined SDK hash.")
}
val sdkNoticeSource = File(sdkFile.parentFile, "verified-weartak-plugin-sdk-notices")
val sdkNoticeFiles = listOf("LICENSE", "LICENSE-ADDITIONAL-PERMISSION.md")

val hostServicesSdkPath = providers.gradleProperty("weartakHostServicesSdkAar").orNull
    ?: throw GradleException("Set -PweartakHostServicesSdkAar to the verified host-services SDK AAR.")
val hostServicesSdkFile = file(hostServicesSdkPath)
if (!File(hostServicesSdkPath).isAbsolute || !hostServicesSdkFile.isFile) {
    throw GradleException("weartakHostServicesSdkAar must be an absolute path to an existing file.")
}
// Includes the OpenVPN host-services v1 AIDL contract; must match the host that binds this plugin.
val approvedHostServicesSdkEntryHashes = mapOf(
    "AndroidManifest.xml" to "2a76559914cc535daaa2f9f486351ff47f1436f5d2f11c86fc9c2985957d8caf",
    "R.txt" to "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
    "classes.jar" to "69f891f5f3c9c04b8511eb9528f5e0ec96128e36ef933ab19009f8e522102abd",
    "proguard.txt" to "0834f3b925448c7fca332d58dd50cbf73e30ba0199bfce3dd39a638a88f6b05d",
    "META-INF/com/android/build/gradle/aar-metadata.properties" to
        "9cc8517bbdf06d879f57a2cfd6f8c6914e48800d443421cd850971945f98e7b2",
)
ZipFile(hostServicesSdkFile).use { archive ->
    val archiveEntries = archive.entries().asSequence()
        .filterNot { it.isDirectory }
        .toList()
    if (archiveEntries.size != approvedHostServicesSdkEntryHashes.size) {
        throw GradleException("Host-services SDK AAR contains unexpected entries.")
    }
    val actualEntries = archiveEntries.associate { entry ->
        val digest = MessageDigest.getInstance("SHA-256")
        archive.getInputStream(entry).use { input ->
            if (entry.name == "AndroidManifest.xml" || entry.name == "proguard.txt") {
                val canonicalText = input.readBytes().toString(Charsets.UTF_8)
                    .replace("\r\n", "\n")
                    .replace("\r", "\n")
                digest.update(canonicalText.toByteArray(Charsets.UTF_8))
            } else {
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
        }
        entry.name to digest.digest().joinToString("") { "%02x".format(it) }
    }
    if (actualEntries != approvedHostServicesSdkEntryHashes) {
        val differences = (actualEntries.keys + approvedHostServicesSdkEntryHashes.keys)
            .distinct()
            .sorted()
            .filter { actualEntries[it] != approvedHostServicesSdkEntryHashes[it] }
            .joinToString { name ->
                val actual = actualEntries[name] ?: "missing"
                val expected = approvedHostServicesSdkEntryHashes[name] ?: "absent"
                "$name=$actual (expected $expected)"
            }
        throw GradleException(
            "Host-services SDK AAR contents do not match the pinned core contract build: $differences",
        )
    }
}

val releaseKeystoreFile = if (releaseSigningConfigured) {
    val encoded = releaseSigningVariables.getValue("WEARTAK_RELEASE_KEYSTORE_B64").get()
    val keystoreBytes = try {
        Base64.getDecoder().decode(encoded.filterNot { it.isWhitespace() })
    } catch (_: IllegalArgumentException) {
        throw GradleException("WEARTAK_RELEASE_KEYSTORE_B64 is not valid base64.")
    }
    if (keystoreBytes.isEmpty()) {
        throw GradleException("WEARTAK_RELEASE_KEYSTORE_B64 is empty.")
    }
    var temporaryKeystore: java.nio.file.Path? = null
    var ready = false
    try {
        val path = Files.createTempFile("weartak-plugin-release-", ".jks")
        temporaryKeystore = path
        if (Files.getFileAttributeView(path, PosixFileAttributeView::class.java) == null) {
            throw GradleException("Release signing requires a private POSIX temporary directory.")
        }
        Files.setPosixFilePermissions(
            path,
            setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
        )
        Files.write(path, keystoreBytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)
        ready = true
    } finally {
        keystoreBytes.fill(0)
        if (!ready) temporaryKeystore?.let { Files.deleteIfExists(it) }
    }
    val signingFile = requireNotNull(temporaryKeystore)
    gradle.addBuildListener(object : BuildAdapter() {
        @Suppress("OVERRIDE_DEPRECATION")
        override fun buildFinished(result: BuildResult) {
            Files.deleteIfExists(signingFile)
        }
    })
    signingFile.toFile()
} else {
    null
}

val wearTakReleaseSignerSha256 = "1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d"

val emulatorAbi = providers.gradleProperty("weartakEmulatorAbi")
    .orElse(providers.gradleProperty("weartakDebugAbi")).orNull
if (emulatorAbi != null && emulatorAbi !in setOf("x86_64", "arm64-v8a")) {
    throw GradleException("OpenVPN plugin emulator ABI must be x86_64 or arm64-v8a")
}

android {
    // Package and namespace are part of the host's provider identity; do not change.
    namespace = "com.aitech.weartak_civ"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aitech.weartak.openvpn"
        minSdk = 34
        targetSdk = 34
        manifestPlaceholders["pluginBindPermission"] = "com.weartak.plugin.permission.BIND_PLUGIN"
        manifestPlaceholders["pluginAppLabel"] = "OpenVPN"
        manifestPlaceholders["pluginActivityLabel"] = "WearTAK Plugin OpenVPN"
        // Same scheme as WearTAK and other plugins (WEARTAK-239): each CI pipeline gets a unique,
        // increasing versionCode so published APKs upgrade in place (including via MDMs).
        val baseVersionCode = 590
        val baseVersionName = "5.9.0"
        val ciPipelineIid = System.getenv("CI_PIPELINE_IID")?.let {
            it.toIntOrNull() ?: throw GradleException("CI_PIPELINE_IID must be an integer.")
        }
        if (ciPipelineIid != null) {
            if (ciPipelineIid !in 1..9999) {
                throw GradleException("CI_PIPELINE_IID $ciPipelineIid is outside the versionCode pipeline range (1-9999).")
            }
            val sha = System.getenv("CI_COMMIT_SHORT_SHA") ?: "local"
            versionCode = baseVersionCode * 10000 + ciPipelineIid
            versionName = "$baseVersionName-p$ciPipelineIid+$sha"
        } else {
            versionCode = baseVersionCode
            versionName = baseVersionName
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (emulatorAbi != null) {
            ndk {
                abiFilters.clear()
                abiFilters.add(emulatorAbi)
            }
        }
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("wearTakRelease") {
                storeFile = releaseKeystoreFile
                storePassword = releaseSigningVariables.getValue("RELEASE_STORE_PASSWORD").get()
                keyAlias = releaseSigningVariables.getValue("RELEASE_KEY_ALIAS").get()
                keyPassword = releaseSigningVariables.getValue("RELEASE_KEY_PASSWORD").get()
            }
        }
        if (devSigningConfigured) {
            create("wearTakDev") {
                storeFile = file(devSigningVariables.getValue("WEARTAK_DEV_KEYSTORE").get())
                storePassword = devSigningVariables.getValue("WEARTAK_DEV_STORE_PASSWORD").get()
                keyAlias = devSigningVariables.getValue("WEARTAK_DEV_KEY_ALIAS").get()
                keyPassword = devSigningVariables.getValue("WEARTAK_DEV_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        getByName("release") {
            isDebuggable = false
            signingConfig = if (releaseSigningConfigured) {
                signingConfigs.getByName("wearTakRelease")
            } else {
                null
            }
        }
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            isDebuggable = false
            signingConfig = if (devSigningConfigured) {
                signingConfigs.getByName("wearTakDev")
            } else {
                null
            }
            manifestPlaceholders["pluginBindPermission"] =
                "com.weartak.wearos.dev.permission.BIND_PLUGIN"
            manifestPlaceholders["pluginAppLabel"] = "OpenVPN Dev"
            manifestPlaceholders["pluginActivityLabel"] = "WearTAK Plugin OpenVPN Dev"
        }
    }

    buildFeatures {
        aidl = true
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    ndkVersion = "27.0.12077973"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint { abortOnError = true }
}

val sdkNoticeAssets = layout.buildDirectory.dir("generated/pluginSdkNotices")
val sdkNotices = tasks.register<Copy>("generatePluginSdkNotices") {
    from(sdkNoticeSource) {
        include(sdkNoticeFiles)
        into("licenses/weartak-plugin-sdk")
    }
    into(sdkNoticeAssets)
    doFirst {
        sdkNoticeFiles.forEach { name ->
            if (!File(sdkNoticeSource, name).isFile) {
                throw GradleException("Missing plugin SDK notice $name; run ci/prepare_pinned_plugin_sdk.sh")
            }
        }
    }
}

val nativeThirdPartySource = file("src/main/cpp/third_party")
val nativeNoticeAssets = layout.buildDirectory.dir("generated/nativeThirdPartyNotices")
val nativeNoticeFiles = listOf(
    "README.md",
    "asio/LICENSE_1_0.txt",
    "fmt/LICENSE",
    "lwip/COPYING",
    "lz4/LICENSE",
    "lz4/lib/LICENSE",
    "mbedtls/LICENSE",
    "mbedtls/framework/LICENSE",
    "openvpn3/LICENSE.md",
    "openvpn3/LICENSES/AGPL-3.0-only.txt",
    "openvpn3/LICENSES/MPL-2.0.txt",
    "openvpn3/LICENSES/openvpn3-openssl-exception.txt",
    "openvpn3/openvpn/http/LICENSE_1_0.txt",
)
val nativeNotices = tasks.register<Copy>("generateNativeThirdPartyNotices") {
    from(nativeThirdPartySource) {
        include(nativeNoticeFiles)
        includeEmptyDirs = false
        eachFile { path = "licenses/native/$path" }
    }
    into(nativeNoticeAssets)
    doFirst {
        nativeNoticeFiles.forEach { name ->
            if (!File(nativeThirdPartySource, name).isFile) {
                throw GradleException("Missing native dependency notice: $name")
            }
        }
    }
}
android.sourceSets.getByName("main").assets.srcDir(sdkNoticeAssets)
android.sourceSets.getByName("main").assets.srcDir(nativeNoticeAssets)
tasks.named("preBuild").configure {
    dependsOn(sdkNotices, nativeNotices)
}

dependencies {
    implementation(files(sdkFile))
    implementation(files(hostServicesSdkFile))

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.wear.compose:compose-material:1.4.1")
    implementation("androidx.wear.compose:compose-foundation:1.4.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.google.code.gson:gson:2.13.1")
    implementation("androidx.core:core-ktx:1.15.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

val cleanupReleaseSigningInput = tasks.register("cleanupReleaseSigningInput") {
    doLast {
        releaseKeystoreFile?.let { Files.deleteIfExists(it.toPath()) }
    }
}

tasks.configureEach {
    if (name == "packageRelease") {
        finalizedBy(cleanupReleaseSigningInput)
    }
}

tasks.register("verifyReleaseSigning") {
    dependsOn("assembleRelease")

    doLast {
        val releaseApkDirectory = layout.buildDirectory.dir("outputs/apk/release").get().asFile
        val expectedApkName = if (releaseSigningConfigured) "app-release.apk" else "app-release-unsigned.apk"
        val releaseApks = releaseApkDirectory.listFiles()
            .orEmpty()
            .filter { it.extension.equals("apk", ignoreCase = true) }
        val releaseApk = releaseApks.singleOrNull { it.name == expectedApkName }
            ?: throw GradleException("Expected exactly one $expectedApkName release artifact.")

        val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val apksignerName = if (windows) "apksigner.bat" else "apksigner"
        val apksigner = androidComponents.sdkComponents.sdkDirectory.get().asFile
            .resolve("build-tools")
            .listFiles()
            .orEmpty()
            .sortedByDescending { it.name }
            .map { it.resolve(apksignerName) }
            .firstOrNull { it.isFile }
            ?: throw GradleException("Android build-tools apksigner is unavailable.")

        val command = mutableListOf<String>()
        if (windows) command.addAll(listOf("cmd.exe", "/c", apksigner.absolutePath))
        else command.add(apksigner.absolutePath)
        command.addAll(listOf("verify", "--print-certs", releaseApk.absolutePath))
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        val result = exec {
            commandLine(command)
            standardOutput = stdout
            errorOutput = stderr
            isIgnoreExitValue = true
        }
        val diagnostics = stdout.toString("UTF-8") + stderr.toString("UTF-8")
        if (releaseSigningConfigured) {
            if (result.exitValue != 0) {
                throw GradleException("Release APK signature verification failed.")
            }
            val signers = Regex("Signer #\\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})")
                .findAll(diagnostics)
                .map { it.groupValues[1].lowercase() }
                .toList()
            if (signers != listOf(wearTakReleaseSignerSha256)) {
                throw GradleException("Release APK signer does not match the pinned WearTAK signer.")
            }
            logger.lifecycle("Release APK signer matches pinned WearTAK certificate.")
        } else {
            if (result.exitValue == 0 || !diagnostics.contains("DOES NOT VERIFY", ignoreCase = true)) {
                throw GradleException("Release APK was not confirmed unsigned.")
            }
            logger.lifecycle("Release APK is explicitly unsigned; no signing inputs were provided.")
        }
    }
}

tasks.register("verifyDevSigning") {
    dependsOn("assembleDev")

    doLast {
        val devApkDirectory = layout.buildDirectory.dir("outputs/apk/dev").get().asFile
        val devApks = devApkDirectory.listFiles()
            .orEmpty()
            .filter { it.extension.equals("apk", ignoreCase = true) }
        val devApk = devApks.singleOrNull { it.name == "app-dev.apk" }
            ?: throw GradleException("Expected exactly one app-dev.apk Dev artifact.")

        val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val sdkDirectory = androidComponents.sdkComponents.sdkDirectory.get().asFile
        val apksignerName = if (windows) "apksigner.bat" else "apksigner"
        val apksigner = sdkDirectory.resolve("build-tools")
            .listFiles()
            .orEmpty()
            .sortedByDescending { it.name }
            .map { it.resolve(apksignerName) }
            .firstOrNull { it.isFile }
            ?: throw GradleException("Android build-tools apksigner is unavailable.")
        val analyzerName = if (windows) "apkanalyzer.bat" else "apkanalyzer"
        val analyzer = sdkDirectory.resolve("cmdline-tools")
            .listFiles()
            .orEmpty()
            .sortedByDescending { it.name }
            .map { it.resolve("bin").resolve(analyzerName) }
            .firstOrNull { it.isFile }
            ?: throw GradleException("Android SDK apkanalyzer is unavailable.")

        fun runTool(executable: File, vararg arguments: String): String {
            val command = mutableListOf<String>()
            if (windows) command.addAll(listOf("cmd.exe", "/c", executable.absolutePath))
            else command.add(executable.absolutePath)
            command.addAll(arguments)
            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            val result = exec {
                commandLine(command)
                standardOutput = stdout
                errorOutput = stderr
                isIgnoreExitValue = true
            }
            if (result.exitValue != 0) {
                throw GradleException("Dev APK verification tool failed.")
            }
            return stdout.toString("UTF-8")
        }
        val diagnostics = runTool(apksigner, "verify", "--print-certs", devApk.absolutePath)
        val signers = Regex("Signer #\\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})")
            .findAll(diagnostics)
            .map { it.groupValues[1].lowercase() }
            .toList()
        if (signers != listOf("a3ed63aa088d53fcd0b5e3f2dabeda4cf06775bbaa0b5d29e4d4a286a16d4830")) {
            throw GradleException("WearTAK Dev APK signer does not match the pinned Dev host certificate.")
        }
        if (runTool(analyzer, "manifest", "application-id", devApk.absolutePath).trim() !=
            "com.aitech.weartak.openvpn.dev"
        ) {
            throw GradleException("WearTAK Dev APK does not use the required Dev package.")
        }
        if (runTool(analyzer, "manifest", "debuggable", devApk.absolutePath).trim() != "false") {
            throw GradleException("WearTAK Dev APK must not be debuggable.")
        }
        val manifest = runTool(analyzer, "manifest", "print", devApk.absolutePath)
        listOf(
            "android:label=\"OpenVPN Dev\"",
            "android:label=\"WearTAK Plugin OpenVPN Dev\"",
            "android:permission=\"com.weartak.wearos.dev.permission.BIND_PLUGIN\"",
            "com.weartak.wearos.dev.permission.BIND_PLUGIN",
            "com.weartak.plugin.action.PLUGIN_SERVICE",
        ).forEach { expected ->
            if (!manifest.contains(expected)) {
                throw GradleException("WearTAK Dev APK manifest is missing a required Dev catalog or service entry.")
            }
        }
        logger.lifecycle("WearTAK Dev APK package, labels, service permission, action, and signer verified.")
    }
}
