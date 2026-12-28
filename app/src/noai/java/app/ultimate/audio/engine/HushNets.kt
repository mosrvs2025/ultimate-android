package app.ultimate.audio.engine

import android.content.Context

/** Cleaning speech is in Ultimate+ only. */
object HushNets { fun able() = false; fun open(c: Context): HushNet = error("Not in this edition") }
