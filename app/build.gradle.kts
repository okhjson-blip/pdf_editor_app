import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.isFile) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}

fun signingValue(propertyKey: String, envKey: String): String? {
    return System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: keystoreProperties.getProperty(propertyKey)?.takeIf { it.isNotBlank() }
}

val releaseStoreFilePath = signingValue("storeFile", "ANDROID_KEYSTORE_PATH")
val releaseStorePassword = signingValue("storePassword", "ANDROID_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "ANDROID_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "ANDROID_KEY_PASSWORD")
val hasReleaseSigning = listOf(
    releaseStoreFilePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { !it.isNullOrBlank() } && releaseStoreFilePath?.let { file(it).isFile } == true

val appVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull()
    ?: System.getenv("APP_VERSION_CODE")?.toIntOrNull()
    ?: 1
val appVersionName = (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() }
    ?: System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
    ?: "1.0.0"
val requireReleaseSigning =
    (project.findProperty("requireReleaseSigning") as String?)?.toBooleanStrictOrNull() == true

if (requireReleaseSigning && !hasReleaseSigning) {
    throw GradleException(
        "Release signing is required (-PrequireReleaseSigning=true), but keystore credentials are missing or the keystore file does not exist."
    )
}

android {
    namespace = "com.simplepdf.editor"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.simplepdf.editor"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                listOf(
                    "http.proxyHost",
                    "http.proxyPort",
                    "https.proxyHost",
                    "https.proxyPort",
                    "javax.net.ssl.trustStoreType"
                ).forEach { key ->
                    System.getProperty(key)?.let { value ->
                        test.systemProperty(key, value)
                    }
                }
            }
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    implementation(libs.pdfbox.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}

val nanumFontUrl =
    "https://raw.githubusercontent.com/google/fonts/main/ofl/nanumgothic/NanumGothic-Regular.ttf"
val nanumFontSha256 =
    "76f45ef4a6bcff344c837c95a7dcc26e017e38b5846d5ae0cdcb5b86be2e2d31"
val nanumFontFile =
    layout.projectDirectory.file("src/main/assets/fonts/NanumGothic-Regular.ttf").asFile

fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

fun resolveEnvHttpsProxy(): Proxy? {
    if (!System.getProperty("https.proxyHost").isNullOrBlank()) return null
    val envProxy = System.getenv("HTTPS_PROXY") ?: System.getenv("https_proxy") ?: return null
    val uri = runCatching { URI(if ("://" in envProxy) envProxy else "http://$envProxy") }.getOrNull()
        ?: return null
    val host = uri.host ?: return null
    val port = if (uri.port > 0) uri.port else 8080
    return Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
}

val downloadNanumGothicFont by tasks.registering {
    group = "assets"
    description = "Downloads NanumGothic-Regular.ttf (SIL OFL) if missing or checksum differs."
    outputs.file(nanumFontFile)

    onlyIf {
        !(nanumFontFile.isFile && sha256Hex(nanumFontFile) == nanumFontSha256)
    }

    doLast {
        nanumFontFile.parentFile.mkdirs()
        val tmpFile = File(nanumFontFile.parentFile, "${nanumFontFile.name}.tmp")
        try {
            logger.lifecycle("Downloading NanumGothic-Regular.ttf from $nanumFontUrl ...")
            val url = URI(nanumFontUrl).toURL()
            val envProxy = resolveEnvHttpsProxy()
            val conn = (if (envProxy != null) url.openConnection(envProxy) else url.openConnection())
                as HttpURLConnection
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "SimplePdfEditor-Gradle-Build")

            val status = conn.responseCode
            if (status != HttpURLConnection.HTTP_OK) {
                throw GradleException("HTTP $status while downloading $nanumFontUrl")
            }

            conn.inputStream.use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            val actualHash = sha256Hex(tmpFile)
            if (actualHash != nanumFontSha256) {
                throw GradleException(
                    "SHA-256 mismatch for NanumGothic-Regular.ttf: expected $nanumFontSha256, got $actualHash"
                )
            }

            Files.move(
                tmpFile.toPath(),
                nanumFontFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
            logger.lifecycle("Downloaded and verified ${nanumFontFile.relativeTo(rootDir)} (${nanumFontFile.length()} bytes)")
        } catch (e: Exception) {
            tmpFile.delete()
            throw GradleException(
                "Failed to download NanumGothic-Regular.ttf automatically (${e.message}). " +
                    "Place NanumGothic-Regular.ttf manually at app/src/main/assets/fonts/NanumGothic-Regular.ttf and re-run.",
                e
            )
        }
    }
}

tasks.matching {
    it.name == "preBuild" ||
        (it.name.startsWith("merge") && it.name.endsWith("Assets")) ||
        (it.name.startsWith("generate") && it.name.endsWith("Assets"))
}.configureEach {
    dependsOn(downloadNanumGothicFont)
}
