plugins { `kotlin-dsl` }

repositories {
    gradlePluginPortal()
    mavenCentral()
}

dependencies { testImplementation("junit:junit:4.13.2") }

tasks.test {
    // The translated programs are compiled together with the runtime of the app.
    inputs.dir("../app/src/main/java/com/akezhan/swift")
    systemProperty("swift.runtime", file("../app/src/main/java").path)
}
