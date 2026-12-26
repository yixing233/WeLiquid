import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreFile = providers.gradleProperty("mdlKeystore").orNull?.let(::file)
    ?: rootProject.file("build/weliquid.jks").takeIf { it.isFile }
    ?: rootProject.file("build/mindlink.jks")

android {
    namespace = "dev.weliquid.sidepanel"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.weliquid"
        minSdk = 33
        targetSdk = 35
        versionCode = providers.gradleProperty("mdlVersionCode").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("mdlVersionName").orNull ?: "1.0.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    signingConfigs {
        if (keystoreFile.isFile) {
            create("release") {
                storeFile = keystoreFile
                storePassword = providers.gradleProperty("mdlKeystorePassword").orNull ?: "mindlink"
                keyAlias = providers.gradleProperty("mdlKeyAlias").orNull ?: "mindlink"
                keyPassword = providers.gradleProperty("mdlKeyPassword").orNull ?: "mindlink"
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            if (providers.gradleProperty("localUpgrade").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            } else if (keystoreFile.isFile) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = providers.gradleProperty("mdlMinify").orNull?.toBoolean() ?: true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    lint {
        checkReleaseBuilds = !providers.gradleProperty("mdlSkipLint").map(String::toBoolean).getOrElse(false)
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

composeCompiler {
    includeComposeMappingFile.set(false)
}

configurations.configureEach {
    exclude(group = "androidx.lifecycle", module = "lifecycle-common-java8")
}

dependencies {
    compileOnly(project(":libxposed-api"))

    implementation("org.luckypray:dexkit:2.0.7")
    implementation("androidx.compose.material3:material3:1.5.0-alpha28")
    implementation("androidx.compose.foundation:foundation:1.13.0-alpha01")
    implementation("androidx.compose.animation:animation:1.13.0-alpha01")
    implementation("androidx.compose.ui:ui:1.13.0-alpha01")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material:material-ripple:1.12.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.10.0")
    implementation("androidx.savedstate:savedstate:1.4.0")
}

val verifyVendoredSources = tasks.register("verifyVendoredSources") {
    val proof = project.file("thirdparty/sourceprovenance/wekit-sidepanel.json")
    inputs.file(proof)
    inputs.files(fileTree("src/main/java/dev/weliquid/sidepanel/vendor/wekit") { include("*.kt") })
    doLast {
        @Suppress("UNCHECKED_CAST")
        val record = groovy.json.JsonSlurper().parse(proof) as Map<String, Any>
        fun sha256(file: java.io.File, source: Boolean = false): String = MessageDigest.getInstance("SHA-256")
            .digest(if (source) file.readText().replace("\r\n", "\n").toByteArray(Charsets.UTF_8) else file.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val sources = record["copiedAndModified"] as List<*>
        for (source in sources) {
            val entry = source as Map<*, *>
            val target = entry["target"] as? String ?: continue
            check(sha256(project.file(target), source = true) == entry["targetSha256"]) {
                "WeKit copied source differs from its recorded diff: $target"
            }
        }
        logger.lifecycle("PASS: WeKit vendored component hashes")
    }
}

tasks.named("preBuild").configure {
    dependsOn(verifyVendoredSources)
}
