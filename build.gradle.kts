import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Base64

import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

plugins {
    id("java-library")
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(8))
sourceSets.test { java.srcDir("examples") }
tasks.register<JavaExec>("transportExample") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("TransportExample")
    val files = listOf("cert", "key", "ca").mapNotNull { providers.gradleProperty(it).orNull }
    require(files.isEmpty() || files.size == 3) { "Provide cert, key and ca together" }
    args(files)
}
repositories { mavenCentral() }
dependencies {
    testImplementation(project(":fpt-client"))
    testImplementation(project(":fpt-server"))
    testImplementation(project(":fpt-transport-netty-tcp"))
    testImplementation(project(":fpt-transport-netty-websocket"))
    testCompileOnly("org.jetbrains:annotations:26.1.0")
}

allprojects {
    apply(plugin = "java")
    dependencies {
        testImplementation("org.junit.jupiter:junit-jupiter-api:5.10.2")
        testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.10.2")
        testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.2")
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        systemProperty("io.netty.eventLoopThreads", "2")
    }
    tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }
}

val moduleDependencies = mapOf(
    "fpt-common" to setOf("fpt-protocol"),
    "fpt-protocol" to emptySet(),
    "fpt-transport-api" to setOf("fpt-protocol"),
    "fpt-client" to setOf("fpt-transport-api"),
    "fpt-server" to setOf("fpt-transport-api"),
    "fpt-transport-netty" to setOf("fpt-transport-api"),
    "fpt-transport-netty-tcp" to setOf("fpt-transport-netty"),
    "fpt-transport-netty-websocket" to setOf("fpt-transport-netty")
)

subprojects {
    apply {
        plugin("java-library")
        plugin("maven-publish")
        plugin("signing")
    }

    group = "io.github.floatingpointmc"
    version = "0.1.1"

    val allowed = moduleDependencies.getValue(name)
    val usesNetty = name.startsWith("fpt-transport-netty")
    val checkDependencies = tasks.register("checkDependencies") {
        val classpath = configurations.getByName("runtimeClasspath").incoming.resolutionResult.rootComponent
        inputs.property("runtimeGraph", classpath.map { root ->
            root.dependencies.filterIsInstance<ResolvedDependencyResult>().map { it.selected.id.displayName }
        })
        doLast {
            for (dependency in classpath.get().dependencies.filterIsInstance<ResolvedDependencyResult>()) {
                val id = dependency.selected.id
                when (id) {
                    is ProjectComponentIdentifier -> check(id.projectName in allowed) { "Unexpected dependency: $id" }
                    is ModuleComponentIdentifier -> check(usesNetty || id.group != "io.netty") { "Unexpected Netty dependency: $id" }
                }
            }
        }
    }
    tasks.named("check") { dependsOn(checkDependencies) }

    repositories {
        mavenCentral()
    }

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(8))
        }

        withSourcesJar()
        withJavadocJar()
    }

    extensions.configure<PublishingExtension> {
        publications {
            create<MavenPublication>("mavenJava") {
                from(components["java"])

                pom {
                    name.set(
                        when (project.name) {
                            "fpt-common" -> "FloatingPointTransport-Common"
                            "fpt-client" -> "FloatingPointTransport-Client"
                            "fpt-server" -> "FloatingPointTransport-Server"
                            "fpt-protocol" -> "FloatingPointTransport-Protocol"
                            "fpt-transport-api" -> "FloatingPointTransport-API"
                            "fpt-transport-netty" -> "FloatingPointTransport-Netty"
                            "fpt-transport-netty-tcp" -> "FloatingPointTransport-TCP"
                            "fpt-transport-netty-websocket" -> "FloatingPointTransport-WebSocket"
                            else -> "FloatingPointTransport-${project.name}"
                        }
                    )
                    description.set(
                        "An embeddable and extensible Java network communication and protocol framework."
                    )

                    url.set("https://github.com/floatingpointmc/fpt")
                    inceptionYear.set("2026")

                    licenses {
                        license {
                            name.set("LGPL-3.0")
                            url.set("https://opensource.org/license/lgpl-3.0")
                        }
                    }

                    developers {
                        developer {
                            id.set("floatingpointmc")
                            name.set("FloatingPoint-MC")
                            email.set("vlouyearlinjinhua@outlook.com")
                        }
                    }

                    scm {
                        url.set("https://github.com/floatingpointmc/fpt")
                        connection.set(
                            "scm:git:git://github.com/floatingpointmc/fpt.git"
                        )
                        developerConnection.set(
                            "scm:git:ssh://github.com/floatingpointmc/fpt.git"
                        )
                    }
                }
            }
        }

        repositories {
            maven {
                name = "central"

                url = uri(
                    "https://ossrh-staging-api.central.sonatype.com/service/local/staging/deploy/maven2/"
                )

                credentials {
                    username = findProperty("ossrhUsername") as? String
                    password = findProperty("ossrhPassword") as? String
                }
            }
        }
    }

    extensions.configure<SigningExtension> {
        setRequired({ gradle.taskGraph.allTasks.any { it is PublishToMavenRepository } })
        useGpgCmd()

        sign(
            extensions
                .getByType<PublishingExtension>()
                .publications["mavenJava"]
        )
    }

    dependencies {
        compileOnly("org.projectlombok:lombok:1.18.36")
        annotationProcessor("org.projectlombok:lombok:1.18.36")
        compileOnly("org.jetbrains:annotations:26.1.0")
        testCompileOnly("org.jetbrains:annotations:26.1.0")
    }
}

tasks.register("publishToCentralPortal") {
    group = "publishing"
    description = "Publishes all modules to Maven Central Portal."

    dependsOn(subprojects.map { "${it.path}:publish" })

    doLast {
        val username = providers.gradleProperty("ossrhUsername").orNull
            ?: throw GradleException("Missing ossrhUsername")

        val password = providers.gradleProperty("ossrhPassword").orNull
            ?: throw GradleException("Missing ossrhPassword")

        val namespace = "io.github.floatingpointmc"

        val credentials = Base64.getEncoder().encodeToString(
            "$username:$password".toByteArray(Charsets.UTF_8)
        )

        val url = URL(
            "https://ossrh-staging-api.central.sonatype.com" +
                    "/manual/upload/defaultRepository/$namespace" +
                    "?publishing_type=user_managed"
        )

        val connection = url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30_000
            connection.readTimeout = 60_000
            connection.doOutput = true

            connection.setRequestProperty(
                "Authorization",
                "Bearer $credentials"
            )
            connection.setRequestProperty("Accept", "*/*")

            val status = connection.responseCode

            val response = (
                    if (status in 200..299) connection.inputStream
                    else connection.errorStream
                    )?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                } ?: ""

            if (status !in 200..299) {
                throw GradleException(
                    "Central Portal upload failed: HTTP $status\n$response"
                )
            }

            logger.lifecycle("Central Portal submission successful.")
            logger.lifecycle(response)
        } finally {
            connection.disconnect()
        }
    }
}
