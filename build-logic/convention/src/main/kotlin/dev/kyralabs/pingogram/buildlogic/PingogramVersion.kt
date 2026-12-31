package dev.kyralabs.pingogram.buildlogic

/**
 * App version from the `-Pversion=` Gradle property (set by CI from the tag), per `docs/RELEASE.md`.
 *
 * `versionCode = MAJOR * 1_000_000 + MINOR * 10_000 + PATCH * 100 + ABI_INDEX`, so per-ABI APKs
 * get distinct, ordered codes and the universal APK is the lowest.
 */
data class PingogramVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val name: String,
    /** CI build number (`9.8.0.<run>`), so every distributed build is newer than the last. */
    val build: Int = 0,
) {
    /** [abi] is the ABI filter of a split APK, or `null` for the universal APK. */
    fun versionCode(abi: String? = null): Int {
        val abiIndex = ABI_INDEX[abi] ?: error("No versionCode index for ABI '$abi'. Known: ${ABI_INDEX.keys}")
        // Android needs a positive versionCode; only the local 0.0.0-dev fallback would hit 0.
        return (major * 1_000_000 + minor * 10_000 + patch * 100 + abiIndex + build)
            .coerceAtLeast(1)
    }

    companion object {
        const val DEV_VERSION = "0.0.0-dev"

        val ABI_INDEX: Map<String?, Int> =
            mapOf(
                null to 0,
                "armeabi-v7a" to 1,
                "arm64-v8a" to 2,
                "x86_64" to 3,
            )

        private val SEMVER = Regex("""(\d+)\.(\d+)\.(\d+)(?:\.(\d+))?(-[0-9A-Za-z.-]+)?""")
        private const val EXPECTED_FORMAT =
            "Expected MAJOR.MINOR.PATCH[.BUILD][-suffix], e.g. 0.2.0, 9.8.0.123 or 1.0.0-beta.1"

        /** Parses `X.Y.Z` or `X.Y.Z-suffix` (a leading `v` is accepted); null or blank means [DEV_VERSION]. */
        fun parse(raw: String?): PingogramVersion {
            val name = raw?.trim()?.removePrefix("v")?.takeIf { it.isNotEmpty() } ?: DEV_VERSION
            val match = SEMVER.matchEntire(name) ?: error("Invalid -Pversion='$raw'. $EXPECTED_FORMAT")
            val parts = match.destructured.toList()
            val (major, minor, patch) = parts.take(3).map(String::toInt)
            val build = parts[3].toIntOrNull() ?: 0
            require(minor < 100 && patch < 100) {
                "Invalid -Pversion='$raw'. MINOR and PATCH must be below 100 to fit the versionCode formula"
            }
            require(build < 10_000) {
                "Invalid -Pversion='$raw'. BUILD must be below 10000 to fit the versionCode formula"
            }
            require(major < 2_000) { "Invalid -Pversion='$raw'. MAJOR must be below 2000 to fit in an Int" }
            return PingogramVersion(major, minor, patch, name, build)
        }
    }
}
