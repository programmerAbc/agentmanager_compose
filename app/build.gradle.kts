import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

group = "com.agentmanager"
version = "2.0.6"

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":winterm-core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.sqlite.jdbc)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "com.agentmanager.MainKt"

        jvmArgs(
            "-XX:+UseZGC",
            "-XX:+ZGenerational",
            "-Xmx512m",
            "-XX:SoftMaxHeapSize=160m",
            "-XX:ZUncommitDelay=15",
        )

        buildTypes.release.proguard {
            version.set("7.6.1")
            obfuscate.set(false)
            configurationFiles.from(rootProject.file("proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "AgentManagerCompose"
            packageVersion = "2.0.6"
            vendor = "AgentManager"
            description = "AgentManager Compose — Windows Project Terminal & AI Agent Manager"
            modules("java.desktop", "java.datatransfer", "java.logging", "java.sql", "jdk.httpserver")

            windows {
                iconFile.set(project.file("src/main/resources/app-icon.ico"))
                menu = true
                menuGroup = "AgentManager Compose"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "8a3c4f1e-9b2d-4c6e-a512-7e9f0c3b1d84"
            }
        }
    }
}
