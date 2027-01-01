plugins { id("com.android.application") }
val androidJar = configurations.create("androidJar") { isTransitive = false }
val androidHere = tasks.register<Copy>("androidHere") { from(androidJar); into(layout.buildDirectory.dir("android")) }
android {
    namespace = "com.cak3d.claudod"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.cak3d.claudod"
        minSdk = 31
        targetSdk = 36
        versionCode = 9
        versionName = "0.7.0"
        // Only for the emulator, which has no Tailscale: gradlew assembleDebug -PonLoopback=true
        buildConfigField("boolean", "ON_LOOPBACK", (project.findProperty("onLoopback") ?: "false").toString())
    }
    testOptions { unitTests { isIncludeAndroidResources = true; all {
        it.maxHeapSize = "768m"
        // What the tests need goes where Gradle keeps its own things, and not into the home folder.
        it.dependsOn(androidHere); it.systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("android").get().asFile.path); it.systemProperty("robolectric.offline", "true")
        it.systemProperty("java.io.tmpdir", layout.buildDirectory.dir("android").get().asFile.path)
    } } }
    buildFeatures { buildConfig = true }
    // Signed with the key already on this computer, so updates install over earlier copies.
    buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    androidJar.name("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7")
    // The line to the relay, for friends.
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    testImplementation("junit:junit:4.13.2")
    // Android itself, for the tests: they draw his screens to app/build/shots.
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("org.json:json:20250517")
}
