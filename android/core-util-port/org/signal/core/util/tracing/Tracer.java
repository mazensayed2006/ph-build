package org.signal.core.util.tracing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.util.Map;

/**
 * OURS. Their Tracer, with the perfetto wire format taken out.
 *
 * This class exists to fill a ring buffer with method timings and hand them to the debug-log
 * uploader, which serialises them as a perfetto Trace proto. This build has neither the proto
 * classes nor anything that reads the trace, so every method here records nothing and
 * {@link #serialize()} returns null - which the caller already handles, because a build without
 * tracing is a normal state for their code too.
 *
 * The signatures are theirs, so nothing that calls it had to change.
 */
public final class Tracer {

  private static final Tracer INSTANCE = new Tracer();

  private boolean enabled;
  private int     maxBufferSize;

  private Tracer() {}

  public static @NonNull Tracer getInstance() { return INSTANCE; }

  public void setEnabled(boolean enabled) { this.enabled = enabled; }
  public boolean getEnabled() { return enabled; }

  public void setMaxBufferSize(int maxBufferSize) { this.maxBufferSize = maxBufferSize; }
  public int getMaxBufferSize() { return maxBufferSize; }

  public void start(@NonNull String name) {}
  public void start(@NonNull Class<?> clazz) {}
  public void start(@NonNull String name, @Nullable Map<String, String> values) {}
  public void start(@NonNull Class<?> clazz, @Nullable Map<String, String> values) {}

  public void end(@NonNull String name) {}
  public void end(@NonNull Class<?> clazz) {}

  public void cancel() {}
  public void reset() {}

  /** No trace is kept, so there is nothing to serialise. */
  public @Nullable ByteBuffer serialize() { return null; }

  public void dump(@NonNull java.io.PrintStream out) {}
  public static <T> T getInstance(Object... args) { return null; }
  public Tracer(Object... args) { }

  public static Object TrackId = null;
}
