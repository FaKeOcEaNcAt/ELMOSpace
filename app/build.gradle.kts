import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val feedbackChannelKey = providers.environmentVariable("ELMOSPACE_FEEDBACK_KEY")
    .orElse(providers.gradleProperty("elmoFeedbackChannelKey"))
    .orElse(providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText.map { raw ->
        Properties().apply { load(raw.reader()) }.getProperty("elmoFeedbackChannelKey", "")
    })
    .orElse("").get().trim()
require(feedbackChannelKey.isEmpty() || Regex("pfk_[A-Za-z0-9_-]{43}").matches(feedbackChannelKey)) {
    "Invalid ElmoSpace feedback channel key configuration"
}
// Build-time masking keeps the literal out of sources; the APK is not a secret store.
val feedbackMask = MessageDigest.getInstance("SHA-512")
    .digest("ElmoSpace/PFSW/v2".toByteArray()).take(feedbackChannelKey.length)
fun List<Byte>.feedbackJavaBytes() = joinToString(",", "new byte[]{", "}") { "(byte)$it" }

android {
    namespace = "com.profans.elmospace"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.profans.elmospace"
        minSdk = 28
        targetSdk = 36
        versionCode = 37
        versionName = "0.3.0"
        buildConfigField("byte[]", "PFSW_KEY_MASK", feedbackMask.feedbackJavaBytes())
        buildConfigField("byte[]", "PFSW_KEY_MASKED", feedbackChannelKey.mapIndexed { i, c ->
            (c.code xor feedbackMask[i].toInt()).toByte()
        }.feedbackJavaBytes())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            if (providers.gradleProperty("elmoLegacySigning").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.webkit)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
