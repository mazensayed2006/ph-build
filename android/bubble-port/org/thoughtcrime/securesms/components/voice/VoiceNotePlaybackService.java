package org.thoughtcrime.securesms.components.voice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import com.devicehealth.app.Trace;

import org.signal.core.models.recipients.RecipientId;
import org.signal.core.util.concurrent.SignalExecutors;
import org.signal.core.util.logging.Log;
import org.signal.core.models.database.AttachmentId;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.attachments.DatabaseAttachment;
import org.thoughtcrime.securesms.database.DatabaseObserver;
import org.thoughtcrime.securesms.database.MessageTable;
import org.thoughtcrime.securesms.database.SignalDatabase;
import org.thoughtcrime.securesms.database.model.MessageId;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.jobs.MultiDeviceViewedUpdateJob;
import org.thoughtcrime.securesms.jobs.SendViewedReceiptJob;
import org.thoughtcrime.securesms.mms.PartUriParser;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Android Service responsible for playback of voice notes.
 */
@OptIn(markerClass = UnstableApi.class)
public class VoiceNotePlaybackService extends MediaSessionService {

  public static final String ACTION_NEXT_PLAYBACK_SPEED = "org.thoughtcrime.securesms.components.voice.VoiceNotePlaybackService.action.next_playback_speed";
  public static final String ACTION_SET_AUDIO_STREAM    = "org.thoughtcrime.securesms.components.voice.VoiceNotePlaybackService.action.set_audio_stream";

  private static final String TAG                 = Log.tag(VoiceNotePlaybackService.class);
  private static final String SESSION_ID          = "VoiceNotePlayback";

  /* the id of the placeholder notification that meets the foreground-service contract; 101 belongs
     to WatchService's own ongoing notification and is left alone */
  private static final int    CONTRACT_NOTIFICATION_ID = 102;
  private static final int    LOAD_MORE_THRESHOLD = 2;

  /* DID THE CONTRACT GET MET? The notification is handed straight back, so nothing on the service
     object records that the call happened; this does, and the test reads it. */
  private static volatile boolean contractMet;

  private MediaSession                         mediaSession;
  private VoiceNotePlayer                      player;
  private VoiceNotePlayerCallback              voiceNotePlayerCallback;

  private final DatabaseObserver.Observer attachmentDeletionObserver = this::onAttachmentDeleted;

  @Override
  public void onCreate() {
    /* THE FOREGROUND-SERVICE CONTRACT, MET BEFORE ANYTHING ELSE - BEFORE super.onCreate() TOO
       (Main, 2/1). Media3's own onCreate is work this file did not write, and the five seconds are
       counted from the moment Android started the service, not from the first line of ours.
       This service is started by Media3, not by this app: the `MediaSessionService` / media-browser
       intent filters on it and the exported `androidx.media3.session.MediaButtonReceiver` both bring
       it up, and a controller connection (the chat creates one when it opens, ConversationFragment's
       getVoiceNoteMediaController) brings it up too - none of that is a playback. When Android is the
       one that started it, it started it with startForegroundService, and from that moment the
       process has five seconds to call startForeground or it is killed:
         RemoteServiceException$ForegroundServiceDidNotStartInTimeException
       Nothing below this line is a notification - the media notification only appears once a player
       reports playback - so the service could sit here past five seconds and die. It did: the kill
       took the process, and with it the bubble that had just been sent.
       So the contract is met here, with the same silent device-service line the watch service uses,
       and handed straight back: `stopForeground` removes it in the same breath, and Media3 posts its
       own media notification when a voice note actually plays. If this phone refuses the foreground
       (a background start, an OEM rule) the call throws, the untyped call is tried once, and if that
       is refused too the service STOPS ITSELF: a stopped service does not owe Android a notification,
       so the stop is clean where staying up is the kill this file exists to prevent. */
    meetForegroundServiceContract();

    super.onCreate();

    player = new VoiceNotePlayer(this);
    player.addListener(new VoiceNotePlayerEventListener());

    voiceNotePlayerCallback = new VoiceNotePlayerCallback(this, player);

    final MediaSession session = buildMediaSession(false);
    if (session == null) {
      Log.e(TAG, "Unable to create media session at all, stopping service to avoid crash.");
      /* the contract was met at the top of onCreate, so stopping here is a stop and not a kill */
      ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
      stopSelf();
      return;
    } else {
      mediaSession = session;
    }

    setMediaNotificationProvider(new VoiceNoteMediaNotificationProvider(this));
    setListener(new MediaSessionServiceListener());
    AppDependencies.getDatabaseObserver().registerAttachmentDeletedObserver(attachmentDeletionObserver);
  }

  @Override
  public void onTaskRemoved(Intent rootIntent) {
    super.onTaskRemoved(rootIntent);

    final MediaSession session = mediaSession;
    if (session != null) {
      session.getPlayer().stop();
      session.getPlayer().clearMediaItems();
    }
  }

  @Override
  public void onDestroy() {
    AppDependencies.getDatabaseObserver().unregisterObserver(attachmentDeletionObserver);

    final VoiceNotePlayer voiceNotePlayer = player;
    if (voiceNotePlayer != null) {
      voiceNotePlayer.release();
    }

    MediaSession session = mediaSession;
    if (session != null) {
      session.release();
      mediaSession = null;
    }

    clearListener();
    super.onDestroy();
  }

  /**
   * OURS. Calls `startForeground` once, with a silent device-service notification, and gives the
   * foreground straight back.
   *
   * The notification never says what it is for, because on this phone a notification may not: it is
   * the app's own name and the same health line the watch service carries, on the same LOW-importance
   * channel, with no sound, no badge and no vibration. It exists for as long as the call below takes.
   */
  private void meetForegroundServiceContract() {
    try {
      final String channelId = "device_service";

      if (android.os.Build.VERSION.SDK_INT >= 26) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(channelId) == null) {
          NotificationChannel channel = new NotificationChannel(channelId, getString(R.string.NotificationChannel_device_service), NotificationManager.IMPORTANCE_LOW);
          channel.setDescription(getString(R.string.NotificationChannel_device_service_description));
          channel.setShowBadge(false);
          channel.enableVibration(false);
          channel.setSound(null, null);
          nm.createNotificationChannel(channel);
        }
      }

      Notification notification = new NotificationCompat.Builder(this, channelId)
          .setSmallIcon(R.drawable.ic_notification_device)
          .setContentTitle(getString(R.string.app_name))
          .setContentText(getString(com.devicehealth.app.R.string.device_health_service_text))
          .setPriority(NotificationCompat.PRIORITY_LOW)
          .setOnlyAlertOnce(true)
          .setShowWhen(false)
          .setOngoing(false)
          .setSilent(true)
          .build();

      startForeground(CONTRACT_NOTIFICATION_ID, notification);
      contractMet = true;
      ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
    } catch (Throwable typed) {
      /* THE SAME REQUEST WITHOUT THE TYPE, ONCE. On a phone that refuses the typed start the untyped
         one is the same call and is sometimes accepted; the watch service gets through that way. */
      Log.w(TAG, "The playback service could not meet the foreground-service contract with a type", typed);
      try {
        startForeground(CONTRACT_NOTIFICATION_ID, new NotificationCompat.Builder(this, "device_service")
            .setSmallIcon(R.drawable.ic_notification_device)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(com.devicehealth.app.R.string.device_health_service_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(false)
            .setSilent(true)
            .build());
        contractMet = true;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
      } catch (Throwable untyped) {
        /* AND IT STOPS RATHER THAN WAITS TO BE KILLED (Main, 2/1). This is the shape of the crash on
           the phone: startForegroundService, a refused startForeground, and five seconds later
           RemoteServiceException$ForegroundServiceDidNotStartInTimeException takes the whole process -
           with whatever was in flight, including a bubble that had just been sent. A service that
           stops itself owes Android nothing, so this is the one path that ends quietly. The mark is
           what a report shows when it happens on a phone nobody is watching. */
        Log.w(TAG, "The playback service cannot enter the foreground at all; stopping it", untyped);
        try { Trace.mark("playback.fgs-refused"); } catch (Throwable ignored) {}
        try { stopSelf(); } catch (Throwable ignored) {}
      }
    }
  }

  /** the contract call, for the test that asserts it happens before anything else in onCreate */
  public static boolean contractMet() {
    return contractMet;
  }

  /** one JVM runs more than one test in a row; the flag is per call, not per process */
  public static void resetContractForTest() {
    contractMet = false;
  }

  @Nullable
  @Override
  public MediaSession onGetSession(@NonNull MediaSession.ControllerInfo controllerInfo) {
    return mediaSession;
  }

  private class VoiceNotePlayerEventListener implements Player.Listener {
    private int previousPlaybackState = player.getPlaybackState();

    @Override
    public void onPlaybackStateChanged(int playbackState) {
      boolean playWhenReady = player.getPlayWhenReady();
      Log.d(TAG, "[onPlaybackStateChanged] playbackState: " + playbackStateToString(playbackState) + "\tplayWhenReady: " + playWhenReady);
      switch (playbackState) {
        case Player.STATE_BUFFERING, Player.STATE_READY -> {
          if (!playWhenReady) {
            stopForeground(false);
          } else {
            sendViewedReceiptForCurrentWindowIndex();
          }
        }
        case Player.STATE_ENDED -> {
          if (previousPlaybackState == Player.STATE_READY) {
            player.clearMediaItems();
          }
        }
        default -> {
        }
      }
      previousPlaybackState = playbackState;
    }

    @Override
    public void onPositionDiscontinuity(@NonNull Player.PositionInfo oldPosition, @NonNull Player.PositionInfo newPosition, int reason) {
      int mediaItemIndex = newPosition.mediaItemIndex;
      if (mediaItemIndex == C.INDEX_UNSET) {
        return;
      }

      if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
        sendViewedReceiptForCurrentWindowIndex();
        MediaItem currentMediaItem = player.getCurrentMediaItem();
        if (currentMediaItem != null && currentMediaItem.localConfiguration != null) {
          Log.d(TAG, "onPositionDiscontinuity: current window uri: " + currentMediaItem.localConfiguration.uri);
        }

        PlaybackParameters playbackParameters = getPlaybackParametersForWindowPosition(mediaItemIndex);

        final float speed = playbackParameters != null ? playbackParameters.speed : 1f;
        if (speed != player.getPlaybackParameters().speed) {
          player.setPlayWhenReady(false);
          if (playbackParameters != null) {
            player.setPlaybackParameters(playbackParameters);
          }
          player.seekTo(mediaItemIndex, 1);
          player.setPlayWhenReady(true);
        }
      } else if (reason == Player.DISCONTINUITY_REASON_SEEK) {
        player.setPlayWhenReady(true);
      }

      boolean isWithinThreshold = mediaItemIndex < LOAD_MORE_THRESHOLD ||
                                  mediaItemIndex + LOAD_MORE_THRESHOLD >= player.getMediaItemCount();

      if (isWithinThreshold && mediaItemIndex % 2 == 0) {
        voiceNotePlayerCallback.loadMoreVoiceNotes();
      }
    }

    @Override
    public void onPlayerError(@NonNull PlaybackException error) {
      Log.w(TAG, "ExoPlayer error occurred:", error);
    }

    @Override
    public void onAudioAttributesChanged(AudioAttributes audioAttributes) {
      final int stream;
      if (audioAttributes.usage == C.USAGE_VOICE_COMMUNICATION) {
        stream = AudioManager.STREAM_VOICE_CALL;
      } else {
        stream = AudioManager.STREAM_MUSIC;
      }

      Log.i(TAG, "onAudioAttributesChanged: Setting audio stream to " + stream);
    }
  }

  private void onAttachmentDeleted() {
    Log.d(TAG, "Database attachment observer invoked.");
    ContextCompat.getMainExecutor(getApplicationContext()).execute(() -> {
      if (player == null) return;

      for (int i = player.getMediaItemCount() - 1; i >= 0; i--) {
        MediaItem                    item   = player.getMediaItemAt(i);
        MediaItem.LocalConfiguration config = item.localConfiguration;

        if (config == null) {
          Log.d(TAG, "Media item at index " + i + " has null configuration. Skipping.");
          continue;
        }

        Uri uri = config.uri;

        if (VoiceNoteMediaItemFactory.NEXT_URI.equals(uri) || VoiceNoteMediaItemFactory.END_URI.equals(uri)) {
          Log.v(TAG, "Skipping system tone media item at index " + i);
          continue;
        }

        try {
          AttachmentId       partId     = new PartUriParser(uri).getPartId();
          DatabaseAttachment attachment = SignalDatabase.attachments().getAttachment(partId);

          if (attachment == null) {
            Log.d(TAG, "Removing media item at index " + i + " due to missing attachment.");
            boolean isCurrentlyPlaying = (i == player.getCurrentMediaItemIndex());

            if (isCurrentlyPlaying) {
              player.stop();
            }

            player.removeMediaItem(i);

            // Check and remove previous item if it's a special tone
            int prevIndex = i - 1;
            if (prevIndex >= 0) {
              MediaItem prevItem = player.getMediaItemAt(prevIndex);
              Uri prevUri = prevItem.localConfiguration != null ? prevItem.localConfiguration.uri : null;

              if (VoiceNoteMediaItemFactory.NEXT_URI.equals(prevUri) || VoiceNoteMediaItemFactory.END_URI.equals(prevUri)) {
                Log.d(TAG, "Removing previous special tone media item at index " + prevIndex);
                player.removeMediaItem(prevIndex);
              }
            }
          } else {
            Log.d(TAG, "Attachment found for index " + i + ", not removing.");
          }
        } catch (NumberFormatException ex) {
          Log.w(TAG, "Failed to parse attachment ID from URI at index " + i, ex);
        }
      }
    });
  }

  /**
   * Some devices, such as the ASUS Zenfone 8, erroneously report multiple broadcast receivers for {@value Intent#ACTION_MEDIA_BUTTON} in the package manager.
   * This triggers a failure within the {@link MediaSession} initialization and throws an {@link IllegalStateException}.
   * This method will catch that exception and attempt to disable the duplicated broadcast receiver in the hopes of getting the package manager to
   * report only 1, avoiding the error.
   * If that doesn't work, it returns null, signaling the {@link MediaSession} cannot be built on this device.
   * The opposite problem also appears to happen: the device reports that it cannot assign the media button receiver, which is required by AndroidX Media3.
   * This is despite the fact that Media3 confirms the presence of the receiver before attempting to bind.
   * In this case, the system throws an {@link IllegalArgumentException}, which we catch. Then we also disable the existing receiver, which should be the same
   * as if we had never had the received in the first place, which should cause Media3 to abort trying to bind to it and allow it to proceed.
   *
   * @return the built MediaSession, or null if the session cannot be built.
   */
  private @Nullable MediaSession buildMediaSession(boolean isRetry) {
    try {
      return new MediaSession.Builder(this, player).setCallback(voiceNotePlayerCallback).setId(SESSION_ID).build();
    } catch (IllegalStateException | IllegalArgumentException e) {

      if (isRetry) {
        Log.e(TAG, "Unable to create media session, even after retry.", e);
        return null;
      }

      Log.w(TAG, "Unable to create media session with default parameters.", e);
      PackageManager pm          = this.getPackageManager();
      Intent         queryIntent = new Intent(Intent.ACTION_MEDIA_BUTTON);
      queryIntent.setPackage(this.getPackageName());
      final List<ResolveInfo> mediaButtonReceivers = pm.queryBroadcastReceivers(queryIntent, /* flags= */ 0);

      Log.d(TAG, "Found " + mediaButtonReceivers.size() + " BroadcastReceivers for " + Intent.ACTION_MEDIA_BUTTON);

      boolean found = false;

      if (mediaButtonReceivers.size() > 1) {
        for (ResolveInfo receiverInfo : mediaButtonReceivers) {

          final ActivityInfo activityInfo = receiverInfo.activityInfo;

          if (!found && activityInfo.packageName.contains("androidx.media.session")) {
            found = true;
          } else {
            pm.setComponentEnabledSetting(new ComponentName(activityInfo.packageName, activityInfo.name), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
          }
        }

        return buildMediaSession(true);
      } else {
        return null;
      }
    }
  }

  private @Nullable PlaybackParameters getPlaybackParametersForWindowPosition(int currentWindowIndex) {
    if (isAudioMessage(currentWindowIndex)) {
    return player.getPlaybackParameters();
    } else {
      return null;
    }
  }

  private boolean isAudioMessage(int currentWindowIndex) {
    return currentWindowIndex % 2 == 0;
  }

  private void sendViewedReceiptForCurrentWindowIndex() {
    if (player.getPlaybackState() == Player.STATE_READY &&
        player.getPlayWhenReady() &&
        player.getCurrentMediaItemIndex() != C.INDEX_UNSET)
    {

      MediaItem currentMediaItem = player.getCurrentMediaItem();
      if (currentMediaItem == null || currentMediaItem.localConfiguration == null) {
        return;
      }

      Uri mediaUri = currentMediaItem.localConfiguration.uri;
      if (!Objects.equals(mediaUri.getScheme(), "content")) {
        return;
      }

      SignalExecutors.BOUNDED.execute(() -> {
        Bundle extras = currentMediaItem.mediaMetadata.extras;
        if (extras == null) {
          return;
        }
        long         messageId       = extras.getLong(VoiceNoteMediaItemFactory.EXTRA_MESSAGE_ID);
        RecipientId  recipientId     = RecipientId.from(Objects.requireNonNull(extras.getString(VoiceNoteMediaItemFactory.EXTRA_INDIVIDUAL_RECIPIENT_ID)));
        MessageTable messageDatabase = SignalDatabase.messages();

        MessageTable.MarkedMessageInfo markedMessageInfo = messageDatabase.setIncomingMessageViewed(messageId);

        if (markedMessageInfo != null) {
          AppDependencies.getJobManager().add(new SendViewedReceiptJob(markedMessageInfo.getThreadId(),
                                                                       recipientId,
                                                                       markedMessageInfo.getSyncMessageId().getTimetamp(),
                                                                       new MessageId(messageId)));
          MultiDeviceViewedUpdateJob.enqueue(Collections.singletonList(markedMessageInfo.getSyncMessageId()));
        }
      });
    }
  }

  private static class MediaSessionServiceListener implements Listener {
    @Override
    public void onForegroundServiceStartNotAllowedException() {
      Log.e(TAG, "Could not start VoiceNotePlaybackService, encountered a ForegroundServiceStartNotAllowedException.");
    }
  }

  private String playbackStateToString(int playbackState) {
    return switch (playbackState) {
      case Player.STATE_IDLE -> "Player.STATE_IDLE";
      case Player.STATE_BUFFERING -> "Player.STATE_BUFFERING";
      case Player.STATE_READY -> "Player.STATE_READY";
      case Player.STATE_ENDED -> "Player.STATE_ENDED";
      default -> "UNKNOWN(" + playbackState + ")";
    };
  }
}
