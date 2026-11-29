package dev.krishnabuilds.fitness.ui.workout

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reads the workout out loud with the phone's own text-to-speech engine (offline on
 * most phones; nothing is sent anywhere). While it speaks, other audio such as music
 * is ducked, not paused, and comes back to full volume after each line.
 *
 * Lines said before the engine is ready are dropped rather than queued: a late "3, 2,
 * 1" is worse than none.
 */
class VoiceCoach(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private val pending = AtomicInteger(0)
    @Volatile private var ready = false

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            pickLanguage()
            ready = true
        }
    }

    init {
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finished()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
        })
    }

    private fun pickLanguage() {
        val wanted = listOf(Locale.getDefault(), Locale("en", "IN"), Locale.UK, Locale.US)
        wanted.firstOrNull { tts.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }?.let { tts.language = it }
    }

    /** Says [text]. [interrupt] cuts off whatever is being said (a new set beats an old cue). */
    fun say(text: String, interrupt: Boolean = false) {
        if (!ready || text.isBlank()) return
        if (pending.getAndIncrement() == 0) audio.requestAudioFocus(focus)
        val mode = if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts.speak(text, mode, null, "coach-${System.nanoTime()}")
    }

    fun stop() {
        tts.stop()
        pending.set(0)
        audio.abandonAudioFocusRequest(focus)
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }

    private fun finished() {
        if (pending.decrementAndGet() <= 0) {
            pending.set(0)
            audio.abandonAudioFocusRequest(focus)
        }
    }
}

/** The coach for the player, or null when the voice is off (and in previews and tests). */
val LocalVoiceCoach = staticCompositionLocalOf<VoiceCoach?> { null }
