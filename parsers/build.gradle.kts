plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
    compilerOptions.jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
}

tasks.withType<JavaCompile>().configureEach { options.release = 17 }

dependencies {
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    // Real messages, present only on the maintainer's machine. See RealMessagesTest.
    val privateDir = rootProject.layout.projectDirectory.dir("private")
    inputs.files(fileTree(privateDir) { include("labelled.tsv") })
    systemProperty("daftar.privateDir", privateDir.asFile.path)
    testLogging.showStandardStreams = privateDir.asFile.exists()
}
