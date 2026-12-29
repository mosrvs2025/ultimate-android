package app.ultimate.voices

import androidx.compose.runtime.Composable
import app.ultimate.speech.TranscriptDoc

/** Telling voices apart needs a model that only Ultimate+ can fetch, so here there is nothing to show. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun VoicesRow(doc: TranscriptDoc, onDoc: (TranscriptDoc) -> Unit) = Unit

const val VOICES_NOTE = "Speakers are only labels you give; Ultimate does not recognise voices."
