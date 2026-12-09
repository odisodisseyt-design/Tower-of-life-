package com.tower.aithena

/**
 * Minimal JNI surface used only by the isolated Android NDK compatibility spike.
 * The Kotlin game engine remains authoritative; this wrapper is not wired into gameplay.
 */
object AithenaNative {
    init {
        System.loadLibrary("aithena_android_bridge")
    }

    external fun createWorld(width: Int, height: Int): Long
    external fun createNpc(world: Long, id: Int, name: String, type: Int): Long
    external fun updateWorld(world: Long, gameHours: Float): Boolean
    external fun destroyWorld(world: Long)
    external fun smokeTest(): Boolean
}
