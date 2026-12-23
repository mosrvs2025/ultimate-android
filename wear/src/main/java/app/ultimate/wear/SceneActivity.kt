package app.ultimate.wear

import android.app.Activity
import android.hardware.*
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.widget.*
import com.google.android.gms.wearable.*
import org.json.JSONObject

/** Foreground and session-only. Only the selected nearby phone may request a sample. */
class SceneActivity : Activity(), SensorEventListener, MessageClient.OnMessageReceivedListener {
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val messages by lazy { Wearable.getMessageClient(this) }
    private var target: String? = null
    private var rotation: Pair<Long,Float>? = null
    private var latest: Pair<Long,Float>? = null
    private lateinit var status: TextView
    private val samples=java.util.ArrayDeque<String>()
    private var gesture=false
    private var spin=FloatArray(3)
    private var spinAt=0L
    private var lastBuzz=0L
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { gravity = Gravity.CENTER; textSize = 14f; setTextColor(0xff71f6d3.toInt()) }
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.VERTICAL }
        controls.addView(status)
        val detailed=CheckBox(this).apply { text="Gesture mode"; textSize=13f }
        controls.addView(detailed)
        setContentView(ScrollView(this).apply { isFillViewport=true; addView(controls) })
        status.text = "Blueprint\nFinding phone…"
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { list ->
            val phones = list.filter { it.isNearby }
            status.text = if (phones.isEmpty()) "No nearby phone" else "Share wrist motion\nwhile open"
            phones.take(2).forEach { phone ->
                controls.addView(Button(this).apply {
                    text = phone.displayName.take(18)
                    setOnClickListener {
                        if (target != null) { stopSharing(); return@setOnClickListener }
                        gesture=detailed.isChecked
                        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                        if (sensor == null || sensors?.registerListener(this@SceneActivity,sensor,if (gesture) 40000 else 100000) != true) {
                            status.text = "Motion unavailable"
                            return@setOnClickListener
                        }
                        sensors?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { gyro ->
                            sensors?.registerListener(this@SceneActivity,gyro,if (gesture) 40000 else 100000)
                        }
                        target = phone.id
                        messages.addListener(this@SceneActivity)
                        status.text = "Sharing motion\n${phone.displayName.take(14)}"
                        text = "Stop sharing"
                        for (i in 1 until controls.childCount) {
                            val button = controls.getChildAt(i)
                            if (button !== this) button.visibility = android.view.View.GONE
                        }
                        controls.keepScreenOn = true
                        val current = ++generation
                        postDelayed({ if (generation == current && target != null) stopSharing() },300000)
                    }
                })
            }
        }.addOnFailureListener { status.text = "Phone unavailable" }
    }
    private fun stopSharing() { target = null; finish() }
    override fun onPause() {
        generation++
        target = null
        latest = null
        rotation = null
        samples.clear()
        sensors?.unregisterListener(this)
        messages.removeListener(this)
        super.onPause()
        finish()
    }
    override fun onSensorChanged(e: SensorEvent) {
        if (target == null) return
        val sample = e.timestamp/1000000L to kotlin.math.sqrt(e.values.take(3).sumOf { it.toDouble()*it }).toFloat()
        if (e.sensor.type==Sensor.TYPE_GYROSCOPE) {
            rotation=sample
            spin=e.values.copyOf(3)
            spinAt=sample.first
        } else {
            latest=sample
            if (gesture && e.values.size>=3) {
                val rates=if (kotlin.math.abs(sample.first-spinAt)<150) spin else FloatArray(3)
                val axes=e.values.take(3)+rates.toList()
                samples.addLast(sample.first.toString()+","+axes.joinToString(",") { (it*100).toInt().toString() })
                while (samples.size>50) samples.removeFirst()
            }
        }
    }
    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
    override fun onMessageReceived(event: MessageEvent) {
        val id = target ?: return
        if (event.sourceNodeId==id && gesture && event.path=="/ultimate/scene/buzz") {
            val now=SystemClock.elapsedRealtime()
            if (now-lastBuzz>=1200) { lastBuzz=now; status.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
            return
        }
        if (event.sourceNodeId != id || !event.path.startsWith("/ultimate/scene/read/")) return
        val token = event.path.removePrefix("/ultimate/scene/read/")
        if (!token.matches(Regex("[0-9a-f-]{36}"))) return
        val (stamp,value) = latest ?: return
        val age = SystemClock.elapsedRealtime()-stamp
        if (age !in 0L..2000L) return
        val reply = JSONObject().put("Motion","$value,$age")
        rotation?.let { (time,rate) ->
            val delay = SystemClock.elapsedRealtime()-time
            if (delay in 0L..2000L && rate.isFinite()) reply.put("Rotation","$rate,$delay")
        }
        if (gesture && age<400 && event.data?.firstOrNull()?.toInt()==1) reply.put("Wrist",samples.joinToString(";"))
        messages.sendMessage(id,"/ultimate/scene/reply/$token",reply.toString().toByteArray())
    }
}
