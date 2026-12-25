object BuildConfig {
    const val MINECRAFT_VERSION = "1.21.1"
    const val NEOFORGE_VERSION = "21.1.268"

    /**
     * The second number is the terrain number. It has to go up when the same seed and settings give other terrain. Players
     * are then asked before they get the update, because it would leave walls in the worlds they already have.
     */
    private const val TERRAIN_VERSION = "0.5"

    /** For example 0.3.12. The updater of the mod compares these numbers. */
    fun version(): String = "$TERRAIN_VERSION." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
}
