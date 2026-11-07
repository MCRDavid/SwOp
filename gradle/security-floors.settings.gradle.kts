// Security version floors for build tooling.
//
// GitHub's automatic dependency submission records every library Gradle
// resolves, including the ones the Android Gradle plugin, the Kotlin plugin
// and the Unified Test Platform pull in only to run the build. Several of those
// are old versions with published advisories (Netty, gRPC, protobuf, Commons
// Compress, JDOM, Bouncy Castle, jose4j, Guava, HttpClient). None of them ship in the APK.
//
// This script raises each one to a patched release within the same major line,
// so the build behaves the same while the Dependabot alerts close. It never
// downgrades: if a newer plugin already asks for a higher version, that wins.
//
// Dependabot does not update the versions below. Review them when upgrading
// the Android Gradle plugin, and drop any entry the plugin has caught up with.

val securityFloors: Map<String, String> = mapOf(
    // Netty 4.1 line: HTTP/2 rapid reset, SslHandler, codec and header fixes.
    "io.netty:*" to "4.1.140.Final",
    // gRPC 1.57 is affected by HTTP/2 rapid reset; 1.69 is already in the graph.
    "io.grpc:*" to "1.69.1",
    // protobuf 3.x: recursion denial of service fixed in 3.25.5.
    "com.google.protobuf:protobuf-java" to "3.25.9",
    "com.google.protobuf:protobuf-java-util" to "3.25.9",
    "com.google.protobuf:protobuf-kotlin" to "3.25.9",
    // Commons Compress: denial of service fixes in 1.26.0.
    "org.apache.commons:commons-compress" to "1.28.0",
    // JDOM 2: XXE fix in 2.0.6.1.
    "org.jdom:jdom2" to "2.0.6.1",
    // Bouncy Castle 1.8x line.
    "org.bouncycastle:*" to "1.86",
    // jose4j: decompression denial of service fixes.
    "org.bitbucket.b_c:jose4j" to "0.9.6",
    // Guava: deserialization memory allocation fix (GHSA-xxph-c9ww-hj94) in 33.7.2.
    "com.google.guava:guava" to "33.7.2-jre",
    // HttpClient 4.5.6: cross-site scripting fix (GHSA-7r82-7xv7-xcpj) in 4.5.13.
    "org.apache.httpcomponents:httpclient" to "4.5.14",
    "org.apache.httpcomponents:httpmime" to "4.5.14",
)

fun isLower(current: String, floor: String): Boolean {
    val a = current.split('.', '-').map { it.toIntOrNull() ?: 0 }
    val b = floor.split('.', '-').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x < y
    }
    return false
}

fun floorFor(group: String, name: String): String? =
    securityFloors["$group:$name"] ?: securityFloors["$group:*"]

fun applySecurityFloors(configurations: ConfigurationContainer) {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val floor = floorFor(requested.group, requested.name) ?: return@eachDependency
            val current = requested.version ?: return@eachDependency
            if (current.isNotEmpty() && isLower(current, floor)) {
                useVersion(floor)
                because("security floor for build tooling (see gradle/security-floors.settings.gradle.kts)")
            }
        }
    }
}

// Applied from settings.gradle.kts, so this runs before any build script.
// beforeProject fires before each project's plugins are resolved, so it covers
// the plugin classpath (AGP, Kotlin plugin and their libraries) as well as each
// module's own configurations (lint, the test platform, the Kotlin compiler).
gradle.beforeProject {
    applySecurityFloors(buildscript.configurations)
    applySecurityFloors(configurations)
}
