plugins {
    kotlin("jvm") version "2.1.0"
    application
}

group = "uk.ac.leeds"
version = "0.1.0"

application {
    mainClass.set("uk.ac.leeds.unileeds.ApplicationKt")
}

repositories {
    mavenCentral()
}

val ktorVersion = "3.0.3"

dependencies {
    implementation("io.ktor:ktor-server-core-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-netty-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-pebble-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-sessions-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages-jvm:$ktorVersion")
    implementation("ch.qos.logback:logback-classic:1.5.12")

    testImplementation("io.ktor:ktor-server-test-host-jvm:$ktorVersion")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

// Run the app from the project folder so it finds the data/ CSV files.
tasks.named<JavaExec>("run") {
    workingDir = projectDir
}
