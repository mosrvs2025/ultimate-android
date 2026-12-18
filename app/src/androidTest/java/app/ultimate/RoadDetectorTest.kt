package app.ultimate

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.drive.RoadDetector
import app.ultimate.drive.RoadGeometry
import app.ultimate.drive.RoadKind
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Road watch's detector on a real photo (public domain, see androidTest/assets/README.md): a bicycle in front of a parked pickup.
 * It must find both, with boxes inside the picture, using the same model and code as the dash cam.
 */
@RunWith(AndroidJUnit4::class)
class RoadDetectorTest {
    @Test fun findsTheBikeAndTheTruck() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val photo = ins.context.assets.open("road_sample.jpg").use { BitmapFactory.decodeStream(it) }
        val detector = RoadDetector.create(ins.targetContext)
        // MediaPipe ships no 64-bit x86 library, so on an x86_64 emulator there is nothing to run: this test is for phones.
        assumeTrue("MediaPipe has no library for ${android.os.Build.SUPPORTED_ABIS.first()}: ${RoadDetector.lastError}",
            detector != null || RoadDetector.lastError.let { e -> e == null || ("UnsatisfiedLinkError" !in e && "NoClassDefFoundError" !in e) })
        assertNotNull("the detector should start (model ${RoadDetector.MODEL} in the app): ${RoadDetector.lastError}", detector)
        val seen = detector!!.use { it.detect(photo) }
        Log.i("RoadDetectorTest", "seen: $seen")
        assertTrue("a bicycle should be found: $seen", seen.any { it.kind == RoadKind.Bike })
        assertTrue("the pickup should be found as a truck or car: $seen", seen.any { it.kind == RoadKind.Truck || it.kind == RoadKind.Car })
        assertTrue("boxes are fractions of the picture", seen.all { it.left in 0f..1f && it.right in 0f..1f && it.top in 0f..1f && it.bottom in 0f..1f && it.right > it.left })
        // The truck is in the upper right, the bike across the middle.
        val truck = seen.first { it.kind == RoadKind.Truck || it.kind == RoadKind.Car }
        assertTrue("truck on the right: $truck", truck.centerX > 0.5f)
        val d = RoadGeometry.distanceM(truck, photo.width, RoadGeometry.focalPx(photo.width, null, null))
        assertTrue("a distance comes out: $d", d.isFinite() && d > 0f)
    }
}
