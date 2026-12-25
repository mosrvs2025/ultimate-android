package app.ultimate.voice.say

import android.content.Context
import java.io.File

/** These editions have no internet to fetch the voice model with, so they don't carry what runs it. The recorded lines still work where they are included. */
object VoiceMakers {
    fun able(c: Context) = false
    fun open(c: Context, model: File): VoiceMaker = error("Not in this edition")
}
