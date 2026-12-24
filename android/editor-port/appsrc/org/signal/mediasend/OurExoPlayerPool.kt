package org.signal.mediasend

/*
 * OURS, not theirs.
 *
 * Their ExoPlayerPool is abstract on purpose - their app supplies the two answers below - and their
 * app module is not part of what we port. This is that subclass and nothing else: a player built on
 * the application context, and their own default of one simultaneous playback for the editor.
 * Their pool's logic (reserving, releasing, foreground handling) is untouched and is what runs.
 */

import android.annotation.SuppressLint
import androidx.media3.exoplayer.ExoPlayer
import org.signal.video.exo.ExoPlayerPool

@SuppressLint("UnsafeOptInUsageError")
class OurExoPlayerPool : ExoPlayerPool<ExoPlayer>(maximumReservedPlayers = 1) {
  override fun createPlayer(): ExoPlayer = ExoPlayer.Builder(MediaSendDependencies.application).build()
  override fun getMaxSimultaneousPlayback(): Int = 1
}
