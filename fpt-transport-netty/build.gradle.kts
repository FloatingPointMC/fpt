plugins {
    id("java")
}

dependencies {
    api(project(":fpt-transport-api"))
    api(libs.netty.handler)
}