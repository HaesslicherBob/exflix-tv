package com.haesslicherbob.exflix

import android.content.Context
import android.media.MediaCodecList
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import com.haesslicherbob.exflix.data.ClientCaps

private val VIDEO = linkedMapOf("h264" to "video/avc", "hevc" to "video/hevc", "av1" to "video/av01", "vp9" to "video/x-vnd.on2.vp9",
    "vp8" to "video/x-vnd.on2.vp8", "mpeg4" to "video/mp4v-es", "mpeg2video" to "video/mpeg2")
private val AUDIO = linkedMapOf("aac" to "audio/mp4a-latm", "mp3" to "audio/mpeg", "flac" to "audio/flac", "opus" to "audio/opus", "vorbis" to "audio/vorbis",
    "ac3" to "audio/ac3", "eac3" to "audio/eac3", "dts" to "audio/vnd.dts", "truehd" to "audio/true-hd")

/** Was jedes Gerät kann: Rückfall, wenn die Originaldatei nicht läuft. */
val safeCaps = ClientCaps(listOf("mp4"), listOf("h264"), listOf("aac", "mp3"), 20_000_000, readsTracks = false)

/** Was dieses Gerät ohne Umwandlung abspielt. Mehrkanalton zählt auch, wenn Fernseher oder Receiver ihn annimmt. */
@OptIn(UnstableApi::class)
fun deviceCaps(context: Context): ClientCaps {
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        .flatMapTo(HashSet()) { info -> info.supportedTypes.map { it.lowercase() } }
    val output = AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
    val passed = mapOf("ac3" to C.ENCODING_AC3, "eac3" to C.ENCODING_E_AC3, "dts" to C.ENCODING_DTS, "truehd" to C.ENCODING_DOLBY_TRUEHD)
        .filterValues(output::supportsEncoding).keys
    return capsFrom(decoders, passed)
}

fun capsFrom(decoders: Set<String>, passed: Set<String>) = ClientCaps(
    containers = listOf("mp4", "m4v", "mkv", "webm", "mov", "ts", "mpegts"),
    videoCodecs = VIDEO.filter { it.key == "h264" || it.value in decoders }.keys.toList(),
    audioCodecs = AUDIO.filter { it.key in passed || it.key == "aac" || it.value in decoders }.keys.toList() + listOf("pcm_s16le", "pcm_s24le"),
    maxBitrate = 120_000_000)
