package org.drishtimitra.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.drishtimitra.app.vision.MediaPipeFaceDetectorEngine
import org.drishtimitra.app.vision.ObjectDetectorEngine
import org.drishtimitra.app.vision.Yolo26DetectorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelAssetTest {

    companion object {
        const val EXPECTED_SHA256 =
            "b3f50554cb0ea559e90328845f7d9ba4d13c8bff372914d24e06bc8bb72fa896"
        const val EXPECTED_SIZE_BYTES = 7_515_971

        const val EXPECTED_BLAZEFACE_SHA256 =
            "b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f"
        const val EXPECTED_BLAZEFACE_SIZE_BYTES = 229_746

        const val EXPECTED_YOLO26N_SHA256 =
            "474db10fde475b40d5cd74901e36781d2a8df3597b1a8a9c6751e893a63d053b"
        const val EXPECTED_YOLO26N_SIZE_BYTES = 10_363_712
    }

    @Test
    fun bundledModelIsAPresentTfliteFlatbufferWithVerifiedSha256() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(ObjectDetectorEngine.MODEL_ASSET).use { it.readBytes() }
        assertTrue("model is too small", bytes.size > 5_000_000)
        assertEquals(EXPECTED_SIZE_BYTES, bytes.size)
        assertEquals("TFL3", String(bytes, 4, 4, Charsets.US_ASCII))

        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(EXPECTED_SHA256, sha256)
    }

    @Test
    fun bundledBlazeFaceModelIsAPresentTfliteFlatbufferWithVerifiedSha256() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(MediaPipeFaceDetectorEngine.MODEL_ASSET).use { it.readBytes() }
        assertEquals(EXPECTED_BLAZEFACE_SIZE_BYTES, bytes.size)
        assertEquals("TFL3", String(bytes, 4, 4, Charsets.US_ASCII))

        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(EXPECTED_BLAZEFACE_SHA256, sha256)
    }

    @Test
    fun bundledYolo26nModelIsAPresentTfliteFlatbufferWithVerifiedSha256() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(Yolo26DetectorEngine.MODEL_ASSET).use { it.readBytes() }
        assertEquals(EXPECTED_YOLO26N_SIZE_BYTES, bytes.size)
        assertEquals("TFL3", String(bytes, 4, 4, Charsets.US_ASCII))

        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(EXPECTED_YOLO26N_SHA256, sha256)
    }
}
