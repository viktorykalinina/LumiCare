plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// В обычном проекте всегда используется встроенный гардероб.
val collectionRoot = if (extra.has("wardrobeRoot")) extra["wardrobeRoot"] as File else null

android {
    namespace = "app.lumicare"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.lumicare"
        minSdk = 28
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0" + if (collectionRoot == null) "" else "-pro"
        resValue("string", "app_name", if (collectionRoot == null) "LumiCare" else "LumiCare Pro")
    }
    sourceSets {
        getByName("main").java.srcDir(collectionRoot?.resolve("main/java") ?: file("src/free/java"))
        getByName("test").java.srcDir(collectionRoot?.resolve("test/java") ?: file("src/freeTest/java"))
    }
    val keys = file(System.getProperty("user.home") + "/.android/lumicare")
    val signingAvailable = keys.resolve("app.p12").isFile && keys.resolve("key.pass").isFile
    if (signingAvailable) {
        signingConfigs.create("local") {
            storeFile = keys.resolve("app.p12")
            storePassword = keys.resolve("key.pass").readText().trim()
            keyAlias = "lumicare"
            keyPassword = storePassword
        }
    }
    buildTypes {
        release {
            if (signingAvailable) signingConfig = signingConfigs.getByName("local")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.01"))
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("com.google.guava:guava:31.1-android")
    implementation("androidx.work:work-runtime-ktx:2.10.2")
    implementation("com.google.android.gms:play-services-auth:21.6.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}
