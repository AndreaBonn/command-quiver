plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// One version for the whole project: the desktop package's __version__ also names the APK, so a tag
// vX.Y.Z publishes .deb and APK with the same number. versionCode grows with it (2.3.0 -> 20300), and
// Android refuses an update whose versionCode is not higher than the installed one.
val projectVersion: String = Regex("__version__\\s*=\\s*\"([^\"]+)\"")
    .find(rootProject.file("../command_quiver/__init__.py").readText())
    ?.groupValues?.get(1)
    ?: throw GradleException("__version__ not found in command_quiver/__init__.py")
val projectVersionCode: Int = projectVersion.split(".").map(String::toInt).let { (major, minor, patch) ->
    require(minor < 100 && patch < 100) { "Version $projectVersion does not fit versionCode" }
    major * 10_000 + minor * 100 + patch
}

// The GitHub API base is fixed in release. Debug builds accept -PcqApiBase=http://10.0.2.2:PORT so the
// emulator can talk to the local fake GitHub server used by the end-to-end test (scripts/fake_github.py).
val githubApiBase = "https://api.github.com"
val debugApiBase = (findProperty("cqApiBase") as String?) ?: githubApiBase
// The update check runs in release only; -PcqUpdateCheck=true turns it on in a debug build to try the dialog.
val debugUpdateCheck = (findProperty("cqUpdateCheck") as String?).toBoolean()

// Release signing comes from Gradle properties or the environment, never from the repository.
fun signingValue(name: String): String? = (findProperty(name) as String?) ?: System.getenv(name)
val releaseSigning = listOf("CQ_KEYSTORE_PATH", "CQ_KEYSTORE_PASSWORD", "CQ_KEY_ALIAS", "CQ_KEY_PASSWORD")
    .associateWith(::signingValue)
val hasReleaseSigning = releaseSigning.values.none { it.isNullOrBlank() }

android {
    namespace = "com.github.commandquiver.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.github.commandquiver.android"
        minSdk = 26
        targetSdk = 37
        versionCode = projectVersionCode
        versionName = projectVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(releaseSigning.getValue("CQ_KEYSTORE_PATH")!!)
                storePassword = releaseSigning.getValue("CQ_KEYSTORE_PASSWORD")
                keyAlias = releaseSigning.getValue("CQ_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("CQ_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // https://developer.android.com/studio/test/coverage-report
            enableUnitTestCoverage = true
            buildConfigField("String", "GITHUB_API_BASE", "\"$debugApiBase\"")
            buildConfigField("boolean", "UPDATE_CHECK", "$debugUpdateCheck")
        }
        release {
            buildConfigField("String", "GITHUB_API_BASE", "\"$githubApiBase\"")
            buildConfigField("boolean", "UPDATE_CHECK", "true")
            optimization {
                enable = true
            }
            proguardFiles("proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    lint {
        // Il controllo ortografico di lint è inglese: segnala "comando" e "momento" come refusi
        disable += "Typos"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    // Trascinamento delle voci (Apache-2.0). Se la build si rompe per questa dipendenza si toglie e si ripiega
    // su detectDragGesturesAfterLongPress a mano
    implementation("sh.calvin.reorderable:reorderable:3.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    // JVM unit tests parse vault.json; the android.jar stub of org.json throws.
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    // Already on the test runtime classpath via ui-test-junit4; declared to close the keyboard in tests
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.0")
}
