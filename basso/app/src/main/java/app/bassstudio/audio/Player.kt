package app.bassstudio.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import app.bassstudio.core.Song
import app.bassstudio.core.Synth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Riproduce la linea scritta (sintetizzata) o l'audio originale rallentato, e dice quale evento
 * sta suonando, per evidenziarlo sullo spartito.
 */
class Player(private val context: Context, private val scope: CoroutineScope) {
    private var track: AudioTrack? = null
    private var media: MediaPlayer? = null
    private var poll: Job? = null

    fun playSynth(song: Song, fromIndex: Int, speed: Double, loop: Boolean, click: Boolean, onEvent: (Int) -> Unit, onEnd: () -> Unit) {
        stop()
        val part = song.copy(events = song.events.drop(fromIndex))
        if (part.events.isEmpty()) { onEnd(); return }
        poll = scope.launch {
            val r = withContext(Dispatchers.Default) { Synth.render(part, speed = speed, click = click, countIn = fromIndex == 0 && click) }
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(r.sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(r.pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            t.write(r.pcm, 0, r.pcm.size)
            if (loop) t.setLoopPoints(0, r.pcm.size, -1)
            track = t
            t.play()
            var last = -1
            while (isActive) {
                val head = if (loop) t.playbackHeadPosition % r.pcm.size else t.playbackHeadPosition
                var idx = -1
                for (i in r.tickStarts.indices) if (r.tickStarts[i] <= head) idx = i else break
                val ev = if (idx >= 0) idx + fromIndex else -1
                if (ev != last) { last = ev; onEvent(ev) }
                if (!loop && head >= r.pcm.size - 1) break
                if (t.playState != AudioTrack.PLAYSTATE_PLAYING) break
                delay(25)
            }
            stop(); onEnd()
        }
    }

    /**
     * La linea col sintetizzatore MIDI di Android (basso vero o pianoforte). Se il telefono non lo
     * sa suonare, si ripiega sul basso sintetico interno: la riproduzione non resta muta.
     */
    fun play(song: Song, fromIndex: Int, voice: app.bassstudio.core.Voice, speed: Double, loop: Boolean, click: Boolean,
             onEvent: (Int) -> Unit, onEnd: () -> Unit) {
        if (voice == app.bassstudio.core.Voice.SYNTH) return playSynth(song, fromIndex, speed, loop, click, onEvent, onEnd)
        stop()
        val part = song.copy(events = song.events.drop(fromIndex))
        if (part.events.isEmpty()) { onEnd(); return }
        val ok = runCatching {
            val r = app.bassstudio.core.MidiWriter.write(part, voice, speed, click, countIn = fromIndex == 0 && click)
            val f = java.io.File(context.cacheDir, "linea.mid").apply { writeBytes(r.bytes) }
            val mp = MediaPlayer()
            mp.setDataSource(f.absolutePath)
            mp.prepare()
            mp.isLooping = loop
            mp.setOnCompletionListener { if (!loop) { stop(); onEnd() } }
            media = mp
            mp.start()
            poll = scope.launch {
                var last = -2
                while (isActive) {
                    val p = media ?: break
                    val sec = runCatching { p.currentPosition / 1000.0 }.getOrDefault(0.0)
                    val tick = (sec / r.secondsPerTick).toInt() - r.countInTicks
                    val idx = if (tick < 0) -1 else part.eventAtTick(tick)
                    val ev = if (idx >= 0) idx + fromIndex else -1
                    if (ev != last) { last = ev; onEvent(ev) }
                    delay(25)
                }
            }
        }.isSuccess
        if (!ok) { stop(); playSynth(song, fromIndex, speed, loop, click, onEvent, onEnd) }
    }

    /** L'audio di partenza, alla velocità scelta (l'intonazione resta quella). */
    fun playOriginal(song: Song, speed: Float, startSec: Double, onEvent: (Int) -> Unit, onEnd: () -> Unit) {
        stop()
        val mp = runCatching { MediaPlayer.create(context, Uri.parse(song.source)) }.getOrNull()
        if (mp == null) { onEnd(); return }
        media = mp
        mp.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
        mp.seekTo((startSec * 1000).toInt())
        mp.setOnCompletionListener { stop(); onEnd() }
        mp.start()
        val q = 60.0 / (if (song.sourceBpm > 0) song.sourceBpm else song.bpm.toDouble()) / 4
        poll = scope.launch {
            var last = -2
            while (isActive) {
                val p = media ?: break
                val sec = runCatching { p.currentPosition / 1000.0 }.getOrDefault(0.0)
                val tick = ((sec - song.sourceOffset) / q).toInt()
                val ev = if (tick < 0) -1 else song.eventAtTick(tick)
                if (ev != last) { last = ev; onEvent(ev) }
                delay(30)
            }
        }
    }

    fun startSecOf(song: Song, index: Int): Double {
        val q = 60.0 / (if (song.sourceBpm > 0) song.sourceBpm else song.bpm.toDouble()) / 4
        return maxOf(0.0, song.sourceOffset + song.startTick(index) * q)
    }

    fun stop() {
        poll?.cancel(); poll = null
        track?.let { runCatching { it.stop() }; it.release() }; track = null
        media?.let { runCatching { it.stop() }; it.release() }; media = null
    }
}
