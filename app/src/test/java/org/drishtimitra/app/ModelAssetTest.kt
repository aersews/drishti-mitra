package org.drishtimitra.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.drishtimitra.app.vision.ObjectDetectorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ModelAssetTest {

    @Test
    fun bundledModelIsAPresentTfliteFlatbuffer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(ObjectDetectorEngine.MODEL_ASSET).use { it.readBytes() }
        assertTrue("model is too small", bytes.size > 5_000_000)
        assertEquals("TFL3", String(bytes, 4, 4, Charsets.US_ASCII))
    }
}

