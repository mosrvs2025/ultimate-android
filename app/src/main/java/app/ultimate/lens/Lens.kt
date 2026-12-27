package app.ultimate.lens

import android.content.Context
import android.content.Intent
import app.ultimate.BuildConfig

/** Opens Alfie's camera, in the editions that have it. */
object Lens {
    private const val PAGE = "app.ultimate.lens.LensActivity"
    val here get() = BuildConfig.HAS_ORB
    /** [spot]: something you showed him, to look at instead of the camera. */
    fun page(c: Context, spot: Long = 0L): Intent = Intent().setClassName(c, PAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (spot != 0L) putExtra("spot", spot) }
    fun open(c: Context) = runCatching { c.startActivity(page(c)) }

    /** What you say for his camera. "Open the camera" stays the phone's own, and "what is this" stays the song that's playing. */
    fun asked(clean: String): Boolean = ASK.matches(clean)
    private val ASK = Regex("(?:open |use |show me )?your (?:camera|eyes)|(?:have a |take a )?look (?:at|through) (?:this|the camera)|what am i looking at|what do you see|read this(?: for me)?|(?:open |start )?(?:the )?smart camera|remember where (?:this|it) is|(?:let me |i want to )?show you something")
}
