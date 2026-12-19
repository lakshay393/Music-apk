package com.beatix.music

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

class PlaybackService : MediaSessionService() {

    companion object {
        val BOOST_CMD = SessionCommand("beatix.boost", Bundle.EMPTY)
    }

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var boostOn = false

    override fun onCreate() {
        super.onCreate()
        val exo = ExoPlayer.Builder(this)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = exo

        exo.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachEffects(audioSessionId)
            }
        })
        attachEffects(exo.audioSessionId)

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, exo)
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(BOOST_CMD)
                        .build()
                    return MediaSession.ConnectionResult.accept(
                        commands,
                        MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                    )
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    if (customCommand == BOOST_CMD) {
                        setBoost(args.getBoolean("on", false))
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun setBoost(on: Boolean) {
        boostOn = on
        equalizer?.enabled = on
        bassBoost?.enabled = on
    }

    private fun attachEffects(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return

        equalizer?.release()
        bassBoost?.release()

        equalizer = try {
            Equalizer(0, sessionId).apply {
                val range = bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                val count = numberOfBands.toInt()
                for (b in 0 until count) {
                    val band = b.toShort()
                    val hz = getCenterFreq(band) / 1000
                    // Bass bands ko boost, mid ko normal, treble ko boost
                    val level = when {
                        hz < 250 -> 600
                        hz >= 3000 -> 500
                        else -> 0
                    }
                    setBandLevel(band, level.coerceIn(minLevel, maxLevel).toShort())
                }
                enabled = boostOn
            }
        } catch (e: Exception) {
            null
        }

        bassBoost = try {
            BassBoost(0, sessionId).apply {
                if (strengthSupported) setStrength(600.toShort())
                enabled = boostOn
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun onDestroy() {
        equalizer?.release()
        bassBoost?.release()
        equalizer = null
        bassBoost = null
        player?.release()
        player = null
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
