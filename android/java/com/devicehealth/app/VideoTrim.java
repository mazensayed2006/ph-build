package com.devicehealth.app;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Presentation;
import androidx.media3.common.Effect;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * Cuts a clip for real: the selection is re-encoded into a new file, and a muted clip goes out
 * with no audio track at all.
 *
 * The numbers follow Signal's own quality tiers (lib/video/.../video/TranscodingConfig.kt and
 * .../videoconverter/utils/VideoConstants.kt): the "high" tier is 720p, 4 Mbps of H.264, AAC at
 * 128 kbps, which is also what their camera records. Clips taller than 720 are scaled down to it;
 * anything at or under 720 keeps its own size.
 */
@OptIn(markerClass = UnstableApi.class)
public class VideoTrim {

    /* the two tiers are Signal's own numbers, and the quality button picks between them:
       STANDARD = DEFAULT_LVL1_STANDARD, 480 short edge at 1.0 Mbps (VideoConstants.kt:20)
       HIGH     = DEFAULT_HIGH,          720 short edge at 4.0 Mbps (VideoConstants.kt:25) */
    private static final int MAX_HEIGHT_HIGH = 720;
    private static final int MAX_HEIGHT_STANDARD = 480;
    private static final int VIDEO_BITRATE_HIGH = 4_000_000;
    private static final int VIDEO_BITRATE_STANDARD = 1_000_000;
    /* the audio track is AAC; media3 1.4.1 has no audio-bitrate knob, so the encoder's own
       default is used (128 kbps on the encoders we have seen, which is Signal's tier) */

    public interface Callback {
        void onProgress(float fraction);
        void onDone(String outPath);
        void onFail(String reason);
    }

    private static volatile Transformer running;
    private static volatile boolean cancelled;

    public static void cancel() {
        cancelled = true;
        Transformer t = running;
        running = null;
        if (t != null) {
            try { t.cancel(); } catch (Throwable ignored) {}
        }
    }

    private static int sourceHeight(String path) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(path);
            String h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            String w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            int hh = h == null ? 0 : Integer.parseInt(h);
            int ww = w == null ? 0 : Integer.parseInt(w);
            return Math.max(hh, ww);       // the long edge, so a landscape clip is judged the same way
        } catch (Throwable t) {
            return 0;
        } finally {
            try { r.release(); } catch (Throwable ignored) {}
        }
    }

    public static void start(final Context ctx, final String inPath, final String outPath,
                             final long startMs, final long endMs, final boolean mute,
                             final boolean highQuality, final Callback cb) {
        final int MAX_HEIGHT = highQuality ? MAX_HEIGHT_HIGH : MAX_HEIGHT_STANDARD;
        final int VIDEO_BITRATE = highQuality ? VIDEO_BITRATE_HIGH : VIDEO_BITRATE_STANDARD;
        cancelled = false;
        final Handler main = new Handler(Looper.getMainLooper());
        main.post(new Runnable() {
            public void run() {
                try {
                    File in = new File(inPath);
                    if (!in.exists() || in.length() == 0) { cb.onFail("missing source"); return; }

                    MediaItem.ClippingConfiguration.Builder clip =
                            new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs);
                    if (endMs > startMs) clip.setEndPositionMs(endMs);

                    MediaItem.Builder item = new MediaItem.Builder()
                            .setUri(Uri.fromFile(in))
                            .setClippingConfiguration(clip.build());

                    int longEdge = sourceHeight(inPath);
                    List<Effect> videoEffects = Collections.emptyList();
                    if (longEdge > MAX_HEIGHT) {
                        videoEffects = Collections.<Effect>singletonList(Presentation.createForHeight(MAX_HEIGHT));
                    }

                    DefaultEncoderFactory encoder = new DefaultEncoderFactory.Builder(ctx)
                            .setRequestedVideoEncoderSettings(
                                    new VideoEncoderSettings.Builder().setBitrate(VIDEO_BITRATE).build())
                            .build();

                    Transformer.Builder tb = new Transformer.Builder(ctx)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .setEncoderFactory(encoder)
                            .addListener(new Transformer.Listener() {
                                @Override
                                public void onCompleted(androidx.media3.transformer.Composition composition, androidx.media3.transformer.ExportResult result) {
                                    running = null;
                                    if (cancelled) { cb.onFail("cancelled"); return; }
                                    cb.onProgress(1f);
                                    cb.onDone(outPath);
                                }

                                @Override
                                public void onError(androidx.media3.transformer.Composition composition, androidx.media3.transformer.ExportResult result, androidx.media3.transformer.ExportException error) {
                                    running = null;
                                    cb.onFail(error == null ? "export failed" : String.valueOf(error.getMessage()));
                                }
                            });

                    EditedMediaItem edited = new EditedMediaItem.Builder(item.build())
                            .setRemoveAudio(mute)
                            .setEffects(new Effects(Collections.emptyList(), videoEffects))
                            .build();

                    Transformer t = tb.build();
                    running = t;
                    t.start(edited, outPath);

                    final ProgressHolder holder = new ProgressHolder();
                    final Runnable poll = new Runnable() {
                        public void run() {
                            Transformer cur = running;
                            if (cur == null || cancelled) return;
                            try {
                                if (cur.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                                    cb.onProgress(Math.max(0f, Math.min(1f, holder.progress / 100f)));
                                }
                            } catch (Throwable ignored) {}
                            main.postDelayed(this, 400);
                        }
                    };
                    main.postDelayed(poll, 400);
                } catch (Throwable t) {
                    running = null;
                    cb.onFail(t.getMessage() == null ? "transcode failed" : t.getMessage());
                }
            }
        });
    }
}
