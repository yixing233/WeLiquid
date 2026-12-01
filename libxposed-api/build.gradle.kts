import java.io.File
import java.util.Properties

plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

fun findAndroidJar(): File {
    val candidates = mutableListOf<String>()
    val localProps = rootProject.file("local.properties")
    if (localProps.isFile) {
        val props = Properties()
        localProps.inputStream().use { props.load(it) }
        props.getProperty("sdk.dir")?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
    }
    listOf("ANDROID_HOME", "ANDROID_SDK_ROOT").forEach { env ->
        System.getenv(env)?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
    }
    System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let {
        candidates.add(File(it, "Android/Sdk").absolutePath)
    }
    System.getProperty("user.home")?.takeIf { it.isNotBlank() }?.let {
        candidates.add(File(it, "Android/Sdk").absolutePath)
    }

    for (sdkPath in candidates.distinct()) {
        val platformsDir = File(sdkPath, "platforms")
        if (!platformsDir.isDirectory) continue
        val jars = platformsDir.listFiles()
            ?.filter { it.isDirectory && File(it, "android.jar").isFile }
            ?.sortedWith(compareByDescending<File> { dir ->
                val raw = dir.name.removePrefix("android-")
                val parts = raw.split(".", "-").mapNotNull { it.toIntOrNull() }
                (parts.getOrElse(0) { 0 } * 1000) + parts.getOrElse(1) { 0 }
            }.thenByDescending { it.name })
            .orEmpty()
        val chosen = jars.firstOrNull()?.let { File(it, "android.jar") }
        if (chosen != null) return chosen
    }
    throw GradleException(
        "Unable to locate Android SDK platforms/android-*/android.jar; " +
            "set ANDROID_HOME, ANDROID_SDK_ROOT, or sdk.dir in local.properties"
    )
}

dependencies {
    compileOnly(files(findAndroidJar()))
}
