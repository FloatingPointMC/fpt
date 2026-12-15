import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64

import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

plugins {
    id("java")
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
        dependsOn(subprojects.map { it.tasks.named("publish") })
        group = "publishing"
        description =
            "Transfers the OSSRH staging repository to the Central Publisher Portal."

        doLast {
            val username = findProperty("ossrhUsername") as? String
                ?: throw GradleException(
                    "Missing ossrhUsername in gradle.properties"
                )

            val password = findProperty("ossrhPassword") as? String
                ?: throw GradleException(
                    "Missing ossrhPassword in gradle.properties"
                )

            val namespace = "io.github.floatingpointmc"

            val token = Base64.getEncoder().encodeToString(
                "$username:$password".toByteArray(Charsets.UTF_8)
            )

            val url = URI(
                "https://ossrh-staging-api.central.sonatype.com" +
                        "/manual/upload/defaultRepository/" +
                        "$namespace?publishing_type=automatic"
            ).toURL()

            println()
            println("Submitting deployment to Maven Central...")
            println("Namespace: $namespace")

            val connection = url.openConnection() as HttpURLConnection

            try {
                connection.requestMethod = "POST"

                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $token"
                )

                connection.setRequestProperty(
                    "Accept",
                    "application/json"
                )

                connection.doOutput = true

                connection.outputStream.use { }

                val responseCode = connection.responseCode

                val response = try {
                    connection.inputStream
                        .bufferedReader()
                        .use { it.readText() }
                } catch (_: Exception) {
                    connection.errorStream
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        ?: ""
                }

                if (responseCode !in 200..299) {
                    throw GradleException(
                        """
                        Failed to submit deployment to Central.

                        HTTP $responseCode
                        $response
                        """.trimIndent()
                    )
                }

                println("Central deployment submitted successfully.")

                if (response.isNotBlank()) {
                    println(response)
                }
            } finally {
                connection.disconnect()
            }
        }
    }
