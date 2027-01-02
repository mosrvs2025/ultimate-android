package app.ultimate.models

import app.ultimate.cutout.EraserFile
import app.ultimate.karaoke.MusicFile
import app.ultimate.karaoke.VoiceFile
import app.ultimate.retouch.DepthFile
import app.ultimate.voices.SoundFile
import app.ultimate.voices.TurnsFile

/** The ones only Ultimate+ can run. */
internal object MoreModels {
    fun all(): List<Model> = listOf(
        FileModel("eraser", "Smart eraser", "Imagines what was behind something you erase from a photo.", "LaMa by Roman Suvorov and others, Apache 2.0", "Erasing still works, but busy backgrounds come out worse.", listOf(EraserFile), "cutout"),
        FileModel("depth", "Walk into a photo", "Works out what is near and far in a picture, so you can look around inside it.", "Depth Anything V2 Small, Apache 2.0", "The photo editor still works; walking into a photo doesn't.", listOf(DepthFile), "retouch"),
        FileModel("karaoke", "Karaoke", "Takes the voice out of a song, or keeps only the voice.", "Spleeter by Deezer, MIT", "Karaoke can't open new songs.", listOf(VoiceFile, MusicFile), "karaoke"),
        FileModel("voices", "Who said what", "Tells voices apart in a recording.", "pyannote segmentation 3.0, MIT, and WeSpeaker ResNet34-LM, CC BY 4.0", "Names already in your transcripts stay. New ones are set by hand.", listOf(TurnsFile, SoundFile), "recorder"),
    )
}
