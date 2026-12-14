package com.example.myapplication.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class SoundEffect {
    LANE_CHANGE,
    COIN,
    NEAR_MISS,
    POWERUP,
    SHIELD_BREAK,
    CRASH,
    POLICE_SIREN
}

/**
 * Self-contained procedural audio engine using SoundPool (one-shot SFX)
 * and a looping static AudioTrack whose pitch tracks the player's speed.
 */
class GameSoundManager(
    context: Context,
    initialEnabled: Boolean = true
) {
    private val sampleRate = 22050
    private var enabled: Boolean = initialEnabled
    private var released: Boolean = false

    private val soundPool: SoundPool
    private val soundIds = mutableMapOf<SoundEffect, Int>()
    private val loadedSounds = mutableSetOf<Int>()

    private var engineTrack: AudioTrack? = null
    private var isEnginePlaying: Boolean = false

    init {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attributes)
            .build()

        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedSounds.add(sampleId)
            }
        }

        val sfxDir = File(context.cacheDir, "turbo_lane_sfx_v1").apply { mkdirs() }
        loadEffect(sfxDir, SoundEffect.LANE_CHANGE, "lane_change.wav") { synthLaneChange() }
        loadEffect(sfxDir, SoundEffect.COIN, "coin.wav") { synthCoin() }
        loadEffect(sfxDir, SoundEffect.NEAR_MISS, "near_miss.wav") { synthNearMiss() }
        loadEffect(sfxDir, SoundEffect.POWERUP, "powerup.wav") { synthPowerup() }
        loadEffect(sfxDir, SoundEffect.SHIELD_BREAK, "shield_break.wav") { synthShieldBreak() }
        loadEffect(sfxDir, SoundEffect.CRASH, "crash.wav") { synthCrash() }
        loadEffect(sfxDir, SoundEffect.POLICE_SIREN, "siren.wav") { synthPoliceSiren() }

        initEngineTrack()
    }

    fun setEnabled(isEnabled: Boolean) {
        enabled = isEnabled
        if (!enabled) {
            pauseEngine()
        }
    }

    fun play(effect: SoundEffect) {
        if (!enabled || released) return
        val id = soundIds[effect] ?: return
        if (id !in loadedSounds) return
        val volume = when (effect) {
            SoundEffect.LANE_CHANGE -> 0.25f
            SoundEffect.COIN -> 0.65f
            SoundEffect.NEAR_MISS -> 0.72f
            SoundEffect.POWERUP -> 0.70f
            SoundEffect.SHIELD_BREAK -> 0.78f
            SoundEffect.CRASH -> 0.90f
            SoundEffect.POLICE_SIREN -> 0.58f
        }
        runCatching {
            soundPool.play(id, volume, volume, 1, 0, 1.0f)
        }
    }

    fun updateEngine(isPlaying: Boolean, speedKmh: Int, isNitro: Boolean) {
        if (released) return
        if (!enabled || !isPlaying) {
            pauseEngine()
            return
        }
        val track = engineTrack ?: return
        runCatching {
            val speedNorm = ((speedKmh - 85f) / 170f).coerceIn(0f, 1.35f)
            val nitroBoost = if (isNitro) 0.32f else 0f
            val targetRate = (sampleRate * (0.85f + speedNorm * 0.72f + nitroBoost))
                .toInt()
                .coerceIn(14000, 44100)
            track.playbackRate = targetRate
            val volume = if (isNitro) 0.24f else 0.16f
            track.setVolume(volume)
            if (!isEnginePlaying) {
                track.play()
                isEnginePlaying = true
            }
        }
    }

    fun pauseEngine() {
        if (!isEnginePlaying) return
        runCatching {
            engineTrack?.pause()
        }
        isEnginePlaying = false
    }

    fun release() {
        if (released) return
        released = true
        pauseEngine()
        runCatching {
            engineTrack?.stop()
            engineTrack?.release()
        }
        engineTrack = null
        runCatching {
            soundPool.release()
        }
    }

    private fun initEngineTrack() {
        runCatching {
            val samples = synthSeamlessEngineLoop()
            val bufferSizeBytes = samples.size * 2
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSizeBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(samples, 0, samples.size)
            track.setLoopPoints(0, samples.size, -1)
            track.setVolume(0.16f)
            engineTrack = track
        }
    }

    private fun loadEffect(
        dir: File,
        effect: SoundEffect,
        fileName: String,
        generator: () -> ShortArray
    ) {
        runCatching {
            val file = File(dir, fileName)
            if (!file.exists() || file.length() < 44L) {
                writeWavFile(file, generator(), sampleRate)
            }
            val id = soundPool.load(file.absolutePath, 1)
            soundIds[effect] = id
        }
    }

    private fun synthSeamlessEngineLoop(): ShortArray {
        // Exactly 0.5s buffer with integer cycles for click-free infinite looping
        val count = sampleRate / 2
        val out = ShortArray(count)
        val baseCycles = 32.0 // 64 Hz fundamental engine rumble
        for (i in 0 until count) {
            val phase = (i.toDouble() / count) * 2.0 * PI
            val f1 = sin(phase * baseCycles) * 0.45
            val f2 = sin(phase * baseCycles * 2.0) * 0.30
            val f3 = sin(phase * baseCycles * 3.0) * 0.16
            val f4 = sin(phase * baseCycles * 4.0) * 0.08
            val throb = 0.88 + 0.12 * sin(phase * 8.0)
            val sample = ((f1 + f2 + f3 + f4) * throb).coerceIn(-1.0, 1.0)
            out[i] = (sample * Short.MAX_VALUE * 0.65).toInt().toShort()
        }
        return out
    }

    private fun synthLaneChange(): ShortArray {
        val count = (sampleRate * 0.06).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 320.0 + 180.0 * t
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(t * PI) * (1.0 - t * 0.4)
            out[i] = (sin(phase) * env * Short.MAX_VALUE * 0.45).toInt().toShort()
        }
        return out
    }

    private fun synthCoin(): ShortArray {
        val count = (sampleRate * 0.16).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = if (t < 0.35) 1318.5 else 1975.5 // E6 -> B6 crisp chime
            phase += 2.0 * PI * freq / sampleRate
            val env = exp(-t * 5.2) * (1.0 - exp(-t * 90.0))
            val tone = sin(phase) * 0.78 + sin(phase * 2.0) * 0.22
            out[i] = (tone * env * Short.MAX_VALUE * 0.85).toInt().toShort()
        }
        return out
    }

    private fun synthNearMiss(): ShortArray {
        val count = (sampleRate * 0.25).toInt()
        val out = ShortArray(count)
        var lp = 0.0
        var phase = 0.0
        val rng = Random(42)
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val bell = sin(t * PI)
            // Filtered wind whoosh
            val noise = rng.nextDouble(-1.0, 1.0)
            val cutoff = 0.08 + 0.28 * bell
            lp += (noise - lp) * cutoff
            // Doppler tone drop
            val freq = 420.0 - 260.0 * t
            phase += 2.0 * PI * freq / sampleRate
            val signal = (lp * 1.45 + sin(phase) * 0.25) * bell
            out[i] = (signal.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.85).toInt().toShort()
        }
        return out
    }

    private fun synthPowerup(): ShortArray {
        val count = (sampleRate * 0.28).toInt()
        val out = ShortArray(count)
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50) // C5 E5 G5 C6
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val noteIndex = (t * notes.size).toInt().coerceIn(0, notes.lastIndex)
            val freq = notes[noteIndex]
            phase += 2.0 * PI * freq / sampleRate
            val env = (1.0 - t * 0.65) * sin(((t * notes.size) % 1.0) * PI).coerceAtLeast(0.25)
            val tone = sin(phase) * 0.7 + sin(phase * 2.0) * 0.3
            out[i] = (tone * env * Short.MAX_VALUE * 0.8).toInt().toShort()
        }
        return out
    }

    private fun synthShieldBreak(): ShortArray {
        val count = (sampleRate * 0.26).toInt()
        val out = ShortArray(count)
        val rng = Random(7)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 760.0 * exp(-t * 3.8)
            phase += 2.0 * PI * freq / sampleRate
            val env = exp(-t * 5.0)
            val shatter = rng.nextDouble(-1.0, 1.0) * exp(-t * 9.0) * 0.55
            val signal = (sin(phase) * 0.65 + shatter) * env
            out[i] = (signal.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.9).toInt().toShort()
        }
        return out
    }

    private fun synthCrash(): ShortArray {
        val count = (sampleRate * 0.42).toInt()
        val out = ShortArray(count)
        val rng = Random(99)
        var phase = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 140.0 * exp(-t * 3.5) + 32.0
            phase += 2.0 * PI * freq / sampleRate
            val noise = rng.nextDouble(-1.0, 1.0)
            lp += (noise - lp) * 0.35
            val env = exp(-t * 4.2)
            val impact = (sin(phase) * 0.72 + lp * 0.85) * env
            out[i] = (impact.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.95).toInt().toShort()
        }
        return out
    }

    private fun synthPoliceSiren(): ShortArray {
        val count = (sampleRate * 0.40).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            // Classic wailing yelp: 660Hz <-> 1020Hz
            val freq = 840.0 + 180.0 * sin(t * 2.0 * PI * 2.0)
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(t * PI).coerceAtLeast(0.0)
            val tone = sin(phase) * 0.75 + sin(phase * 3.0) * 0.25
            out[i] = (tone * env * Short.MAX_VALUE * 0.78).toInt().toShort()
        }
        return out
    }

    private fun writeWavFile(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) {
            body.putShort(s)
        }

        FileOutputStream(file).use { fos ->
            fos.write(header)
            fos.write(body.array())
        }
    }
}
