plugins { id("com.android.application") }
android {
    namespace = "com.cak3d.claudod"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.cak3d.claudod"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        // Only for the emulator, which has no Tailscale: gradlew assembleDebug -PonLoopback=true
        buildConfigField("boolean", "ON_LOOPBACK", (project.findProperty("onLoopback") ?: "false").toString())
    }
    buildFeatures { buildConfig = true }
    // Signed with the key already on this computer, so updates install over earlier copies.
    buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies { testImplementation("junit:junit:4.13.2") }
