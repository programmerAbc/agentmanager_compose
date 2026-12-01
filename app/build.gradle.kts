import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

group = "com.agentmanager"
version = "2.0.11"

kotlin {
    jvmToolchain(25)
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
    implementation(libs.jbr.api)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

compose.desktop {
    application {
        mainClass = "com.agentmanager.MainKt"
        javaHome = "D:/develop/jdk/jbrsdk-25.0.5.1-windows-x64-b635.102"

        jvmArgs(
            "-XX:+UseG1GC",
            "-XX:+UseCompactObjectHeaders",
            "-Xms24m",
            "-Xmx384m",
            "-XX:ParallelGCThreads=2",
            "-XX:ConcGCThreads=1",
            "-XX:G1ConcRefinementThreads=2",
            "-XX:CICompilerCount=3",
            "-XX:ReservedCodeCacheSize=96m",
            "-XX:MinHeapFreeRatio=15",
            "-XX:MaxHeapFreeRatio=30",
            "-XX:MaxGCPauseMillis=10",
            "-XX:G1PeriodicGCInterval=15000",
            "-XX:G1PeriodicGCSystemLoadThreshold=0",
            "--enable-native-access=ALL-UNNAMED",
        )

        buildTypes.release.proguard {
            version.set("7.10.0")
            obfuscate.set(false)
            configurationFiles.from(rootProject.file("proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "AgentManagerCompose"
            packageVersion = "2.0.11"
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
