plugins { id("cleanyourtv.jvm") }

// Vendored from dadb 2.0.0 via cleanyourtv-app (see NOTICE). Tests were left out of this copy.
dependencies {
    api(project(":core:model"))
    implementation(libs.kotlinx.coroutines.core)
}
