package com.toweroflife

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tower.aithena.AithenaNative
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AithenaRuntimeTest {
    @Test
    fun nativeLibraryLoadsAndCompletesWorldLifecycle() {
        assertTrue("Aithena JNI world/NPC lifecycle smoke test failed", AithenaNative.smokeTest())
    }
}
