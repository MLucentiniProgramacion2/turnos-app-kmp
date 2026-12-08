import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

// DPA-11: a qué host apunta la app. "emulator" (por defecto) llega a la computadora por 10.0.2.2; "usb" es un teléfono
// físico con `adb reverse`, que llega por localhost. Se elige con -Pturnosapp.target=usb o en ~/.gradle/gradle.properties.
// No se acepta un host libre: network_security_config.xml solo permite HTTP hacia esos dos.
val target = providers.gradleProperty("turnosapp.target").getOrElse("emulator")
val host = when (target) {
    "emulator" -> "10.0.2.2"
    "usb" -> "localhost"
    else -> throw GradleException("turnosapp.target tiene que ser emulator o usb, no '$target'")
}

// Los puertos de los Compose de los servicios. Se pueden pisar (por ejemplo, con un puerto vacío para probar un servicio
// caído sin apagarlo).
val turnosPort = providers.gradleProperty("turnosapp.turnosPort").getOrElse("8080").toInt()
val catalogoPort = providers.gradleProperty("turnosapp.catalogoPort").getOrElse("8081").toInt()

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.uiToolingPreview)
            implementation(compose.materialIconsExtended)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)

            implementation(libs.voyager.navigator)
            implementation(libs.voyager.tabNavigator)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.cio)
            implementation(libs.ktor.client.negotiation)

            implementation(libs.ktor.serialization.kotlinx.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

android {
    namespace = "ar.edu.um.programacion2.turnosapp"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "ar.edu.um.programacion2.turnosapp"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("String", "TURNOS_BASE_URL", "\"http://$host:$turnosPort\"")
        buildConfigField("String", "CATALOGO_BASE_URL", "\"http://$host:$catalogoPort\"")
    }
    buildFeatures {
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        // Para kotlinx-datetime con minSdk 24: ver android-desugarJdkLibs en libs.versions.toml.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
    coreLibraryDesugaring(libs.android.desugarJdkLibs)
}

// Los tests corren con la JVM en UTC, la zona del emulador y la del CI. Así, si el código usara por error la zona del
// sistema (la del teléfono) en vez de la de atención (DPA-09), los tests de "hoy" fallan en cualquier máquina, también
// en una que esté en Mendoza, donde las dos coinciden y el error pasaría en silencio. Lo vigila un test de AttentionZoneTest.
tasks.withType<Test>().configureEach {
    systemProperty("user.timezone", "UTC")
}
