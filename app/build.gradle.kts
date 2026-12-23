import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Properties
import org.gradle.api.provider.Property
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

abstract class AutoVersionValueSource : ValueSource<String, AutoVersionValueSource.Params> {
  interface Params : ValueSourceParameters {
    val rootDirPath: Property<String>
    val autoBumpEnabled: Property<Boolean>
  }

  override fun obtain(): String {
    val rootDir = File(parameters.rootDirPath.get())
    val propsFile = File(rootDir, "version.properties")
    val jsonFile = File(rootDir, "version.json")
    val srcMainDir = File(rootDir, "app/src/main")
    val versionCatalog = File(rootDir, "gradle/libs.versions.toml")

    val props = Properties()
    if (propsFile.isFile) {
      propsFile.inputStream().use { props.load(it) }
    }

    var versionCode = props.getProperty("versionCode")?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 4
    var buildNumber = props.getProperty("buildNumber")?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: versionCode
    var versionName = props.getProperty("versionName")?.trim()?.takeIf { it.isNotEmpty() } ?: "1.0.3"
    var lastUpdatedDate = props.getProperty("lastUpdatedDate")?.trim()?.takeIf { it.isNotEmpty() } ?: LocalDate.now().toString()
    val storedHash = props.getProperty("sourceHash")?.trim().orEmpty()

    val currentHash = computeSourceHash(rootDir, srcMainDir, versionCatalog)
    val shouldAutoBump = parameters.autoBumpEnabled.getOrElse(true)

    if (shouldAutoBump && currentHash != storedHash) {
      versionCode += 1
      buildNumber = maxOf(buildNumber + 1, versionCode)
      versionName = bumpPatchVersion(versionName)
      lastUpdatedDate = LocalDate.now().toString()

      val propsContent = buildString {
        appendLine("# Automatically maintained by Gradle (AutoVersionValueSource) and scripts/bump_version_code.sh")
        appendLine("# Do not edit sourceHash manually; any change in app/src/main or dependencies auto-increments versionCode, buildNumber, and patch versionName.")
        appendLine("versionCode=$versionCode")
        appendLine("versionName=$versionName")
        appendLine("buildNumber=$buildNumber")
        appendLine("lastUpdatedDate=$lastUpdatedDate")
        appendLine("sourceHash=$currentHash")
      }
      writeAtomic(propsFile, propsContent)
      syncVersionJson(jsonFile, versionCode, versionName, lastUpdatedDate)
    }

    val shortHash = currentHash.take(8)
    return "$versionCode|$versionName|$buildNumber|$shortHash|$lastUpdatedDate"
  }

  private fun computeSourceHash(rootDir: File, srcMainDir: File, versionCatalog: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val filesToHash = mutableListOf<File>()
    if (srcMainDir.isDirectory) {
      srcMainDir.walkTopDown()
        .filter { it.isFile }
        .forEach { filesToHash.add(it) }
    }
    if (versionCatalog.isFile) {
      filesToHash.add(versionCatalog)
    }
    filesToHash.sortBy { it.relativeTo(rootDir).invariantSeparatorsPath }

    val buffer = ByteArray(16 * 1024)
    for (file in filesToHash) {
      val relPath = file.relativeTo(rootDir).invariantSeparatorsPath
      digest.update(relPath.toByteArray(Charsets.UTF_8))
      digest.update(0.toByte())
      file.inputStream().use { input ->
        while (true) {
          val read = input.read(buffer)
          if (read <= 0) break
          digest.update(buffer, 0, read)
        }
      }
      digest.update(0.toByte())
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  private fun bumpPatchVersion(current: String): String {
    val semver = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)(.*)$").matchEntire(current.trim())
    if (semver != null) {
      val (major, minor, patch, suffix) = semver.destructured
      return "$major.$minor.${patch.toInt() + 1}$suffix"
    }
    val twoPart = Regex("^(\\d+)\\.(\\d+)$").matchEntire(current.trim())
    if (twoPart != null) {
      val (major, minor) = twoPart.destructured
      return "$major.$minor.1"
    }
    return if (current.isBlank()) "1.0.1" else "${current.trim()}.1"
  }

  private fun syncVersionJson(jsonFile: File, versionCode: Int, versionName: String, releaseDate: String) {
    if (!jsonFile.isFile) return
    val original = jsonFile.readText(Charsets.UTF_8)
    var updated = original
    updated = Regex("(\"versionCode\"\\s*:\\s*)\\d+").replaceFirst(updated, "$1$versionCode")
    updated = Regex("(\"versionName\"\\s*:\\s*)\"[^\"]*\"").replaceFirst(updated, "$1\"$versionName\"")
    updated = Regex("(\"releaseDate\"\\s*:\\s*)\"[^\"]*\"").replaceFirst(updated, "$1\"$releaseDate\"")
    if (updated != original) {
      writeAtomic(jsonFile, updated)
    }
  }

  private fun writeAtomic(target: File, content: String) {
    val tmp = File(target.parentFile, ".${target.name}.tmp")
    tmp.writeText(content, Charsets.UTF_8)
    if (!tmp.renameTo(target)) {
      target.writeText(content, Charsets.UTF_8)
      tmp.delete()
    }
  }
}

val autoVersionEnabled = providers.gradleProperty("autoVersion")
  .map { !it.equals("false", ignoreCase = true) }
  .orElse(true)

val autoVersionParts = providers.of(AutoVersionValueSource::class) {
  parameters.rootDirPath.set(rootDir.absolutePath)
  parameters.autoBumpEnabled.set(autoVersionEnabled)
}.get().split("|")

val resolvedVersionCode = autoVersionParts.getOrNull(0)?.toIntOrNull() ?: 4
val resolvedVersionName = autoVersionParts.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: "1.0.3"
val resolvedBuildNumber = autoVersionParts.getOrNull(2)?.toIntOrNull() ?: resolvedVersionCode
val resolvedBuildHash = autoVersionParts.getOrNull(3).orEmpty()
val resolvedBuildDate = autoVersionParts.getOrNull(4).orEmpty()

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.subhombazaar.mrbskx"
    minSdk = 24
    targetSdk = 36
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName
    buildConfigField("int", "BUILD_NUMBER", "$resolvedBuildNumber")
    buildConfigField("String", "BUILD_HASH", "\"$resolvedBuildHash\"")
    buildConfigField("String", "BUILD_DATE", "\"$resolvedBuildDate\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  // implementation(libs.firebase.firestore)
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
