// AGP 9 compiles Kotlin itself ("built-in Kotlin"). Declaring the Kotlin plugin here (not applied)
// only pins the Kotlin compiler version that AGP uses, so it matches the Compose compiler plugin.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
