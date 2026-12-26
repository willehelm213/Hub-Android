plugins {
    id("com.android.application") version "8.5.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}

// Assinatura fixa para todos os apps, quando o workflow fornece a keystore
subprojects {
    plugins.withId("com.android.application") {
        val keystorePath = System.getenv("KEYSTORE_FILE")
        if (!keystorePath.isNullOrEmpty()) {
            extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
                signingConfigs.getByName("debug") {
                    storeFile = file(keystorePath)
                    storePassword = System.getenv("KEYSTORE_PASSWORD")
                    keyAlias = "androiddebugkey"
                    keyPassword = System.getenv("KEYSTORE_PASSWORD")
                }
            }
        }
    }
}
