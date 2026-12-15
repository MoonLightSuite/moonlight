plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":script"))
}


fun updateExecutableJar() {
    copy {
        val buildJar = layout.buildDirectory.file("libs/${project.name}-all.jar")
        val projectJarDir = layout.projectDirectory.dir("src/moonlight/jar")
        println("From: $buildJar")
        println("To: $projectJarDir")
        from(buildJar)
        into(projectJarDir)
    }
}

tasks.register<Delete>("clearArtifacts") {
    // delete(...) only registers the targets: they are removed when the task runs
    delete(layout.projectDirectory.dir("src/moonlight/jar"))
    delete(layout.buildDirectory.dir("libs"))
    delete("dist")
}

tasks.clean {
    dependsOn("clearArtifacts")
}

tasks.shadowJar {
    dependsOn("clearArtifacts")
}

tasks.register("distribute") {
    dependsOn("shadowJar")

    doLast {
        updateExecutableJar()
    }
}
