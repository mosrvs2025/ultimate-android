package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class SharedTripTest {
    @Test fun videoTogglesKeepOneContinuousTrip() {
        val session=SharedTrip(1000)
        session.join(false)
        for (i in 0..40) {
            if (i==5 || i==25) session.join(true)
            val p=TripPoint(1000L+i*1000,34.0+i*.0001,-119.0,11f,4f)
            session.fix(i.toLong(),p)
            session.fix(i.toLong(),p.copy(mps=60f))
            if (i==15 || i==35) assertNull(session.leave(true,p.atMs,1,2,3,4))
        }
        val result=checkNotNull(session.leave(false,41000))
        assertTrue(result.distanceM>400)
        assertEquals(11f,result.maxMps,0f)
        assertEquals(8,result.stopSigns)
        assertEquals(9,result.speedTrace.size)
        assertEquals(result.speedTrace,Trip.decode(result.encode())?.speedTrace)
        assertTrue(checkNotNull(Trip.decode(result.encode().substringBeforeLast('\t'))).speedTrace.isEmpty())
        assertNull(session.leave(false,42000))
    }

    @Test fun cameraCanContinueAfterGpsOwnerLeaves() {
        val session=SharedTrip(0)
        session.join(true)
        session.join(false)
        assertNull(session.leave(false,10))
        assertNotNull(session.leave(true,20))
    }

    @Test fun missingSpeedDoesNotMeanStopped() {
        val session=SharedTrip(0)
        session.join(false)
        session.fix(1,TripPoint(1000,34.0,-119.0,10f,3f))
        session.fix(2,TripPoint(2000,34.0,-119.0,null,3f))
        val t=checkNotNull(session.leave(false,3000))
        assertEquals(0L,t.stoppedMs)
        assertEquals(1,t.speedTrace.size)
    }
}
