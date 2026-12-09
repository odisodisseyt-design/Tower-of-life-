package com.tower.aithena

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AithenaNativeInstrumentedTest {
    @Test
    fun nativeWorldNpcUpdateAndDestroyRunOnAndroid() {
        assertTrue("Aithena C API lifecycle failed through JNI", AithenaNative.smokeTest())
    }

    @Test
    fun nativeApiSupportsExplicitWorldLifecycle() {
        val world = AithenaNative.createWorld(8, 8)
        assertTrue("World handle must be non-zero", world != 0L)
        try {
            val npc = AithenaNative.createNpc(world, 2, "Instrumented NPC", 0)
            assertTrue("NPC handle must be non-zero", npc != 0L)
            assertTrue("World update must succeed", AithenaNative.updateWorld(world, 0.1f))
        } finally {
            AithenaNative.destroyWorld(world)
        }
    }
}
