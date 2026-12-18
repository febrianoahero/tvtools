plugins { id("cleanyourtv.android.app") }

android {
    namespace = "app.tvtools"
    defaultConfig {
        applicationId = "app.tvtools"
        versionCode = 1
        versionName = "0.1.0"
        minSdk = 26
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":adb:wire"))
    implementation(project(":adb:session"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
}
