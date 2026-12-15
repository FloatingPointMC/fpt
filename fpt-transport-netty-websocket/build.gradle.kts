plugins { `java-library` }

dependencies {
    api(project(":fpt-transport-netty"))
    implementation(libs.netty.http)
}
