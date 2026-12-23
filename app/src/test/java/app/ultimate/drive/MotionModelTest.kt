package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class MotionModelTest {
    private val order=listOf(1,2,3,1,2,3)
    private fun samples(pattern: List<Int>, skip: Boolean=false, ambiguous: Boolean=false): MotionTrials {
        val m=MotionTrials()
        pattern.forEachIndexed { i,label ->
            repeat(60) { k ->
                val sign=if(k%2==0) 1.0 else -1.0
                m.add("android.sensor.accelerometer",i+1,k*90L,0,sign*(if(ambiguous) 1 else label))
                if (!(skip && i==4) && k%9==0)
                    m.add("mesh.watch.1.Rotation",i+1,k*90L,0,sign*label)
            }
        }
        return m
    }
    @Test fun freshOrderAndLinkedContribution() {
        val model=MotionModel(samples(order,ambiguous=true).freeze(),order)
        val result=checkNotNull(model.predict(samples(order.reversed(),ambiguous=true).freeze()))
        assertEquals("??????",result.phone)
        assertEquals("321321",result.combined)
        assertEquals(1,result.devices)
    }
    @Test fun missingWatchTrialStillScoresPhone() {
        val model=MotionModel(samples(order).freeze(),order)
        val result=checkNotNull(model.predict(samples(order.reversed(),skip=true).freeze()))
        assertEquals("321321",result.phone)
        assertNull(result.combined)
        assertNull(model.predict(emptyMap()))
    }
    @Test fun repeatedTimestampsAreNotCoverage() {
        val m=MotionTrials()
        for (i in 1..6) repeat(100) { m.add("android.sensor.gyroscope",i,0,0,2.0) }
        assertTrue(m.freeze().isEmpty())
    }
}
