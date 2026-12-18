plugins { id("cleanyourtv.jvm") }

// Implements the core.session interfaces of :core:model over :adb:wire. Tests were left out of this copy.
dependencies {
    api(project(":core:model"))
    implementation(project(":adb:wire"))
    implementation(libs.kotlinx.coroutines.core)
}
