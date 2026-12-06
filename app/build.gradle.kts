plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    // KSP runs Room's annotation processor at build time to generate the DAO/database code.
    alias(libs.plugins.ksp)
    // Generates JSON (de)serializers at build time for @Serializable classes (the network DTOs).
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.cosmeticmanager.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cosmeticmanager.app"
        // java.time (LocalDate) requires API 26, which the app uses throughout, so minSdk is 26.
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
    }
}

// Tell Room where to write its generated schema JSON. Committing these files documents the
// database shape at each version and lets Room verify future migrations against it.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.navigation.compose)

    // Room: local SQLite database (L07). room-ktx adds coroutine + Flow support
    // (suspend DAO functions and Flow<List<T>> queries). room-compiler is run by KSP.
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Server sync: Retrofit + OkHttp (REST + WebSocket) and kotlinx.serialization (JSON).
    implementation(libs.retrofit)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(kotlin("test"))

    debugImplementation(libs.androidx.ui.tooling)
}
