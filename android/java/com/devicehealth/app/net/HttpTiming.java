package com.devicehealth.app.net;

import android.os.SystemClock;

import com.devicehealth.app.Trace;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.List;

import okhttp3.Call;
import okhttp3.Connection;
import okhttp3.EventListener;
import okhttp3.Handshake;
import okhttp3.Protocol;
import okhttp3.Request;

/**
 * OURS. Where one request's time went, in one line, for every call the app makes.
 *
 * He reports sending and receiving as slow, and the trace could only say how long a whole call took
 * ({@code perf.send.post=8047ms}). One number cannot tell a slow server from a slow link from a
 * retry, and those are three different fixes: a server slow to answer is the worker's problem, a
 * connect that takes four seconds is DNS or the carrier, and two calls where one would do is ours.
 *
 * OkHttp already knows every one of those moments, so this listens to them and writes them out:
 *
 * <pre>http POST /api/send ok dns=4ms tcp=312ms tls=298ms srv=41ms body=2ms tot=657ms new</pre>
 *
 * {@code srv} is the wait between the last byte of the request and the first byte of the answer -
 * the server's own time, which no amount of app tuning moves. {@code new} means the connection had
 * to be built (DNS, TCP, TLS); a reused one says {@code reused}, and the difference between two such
 * lines is what a kept-alive connection is worth.
 *
 * One line per attempt, and the retry path names its attempts too, so "eight seconds" splits into
 * three calls of two and a half without guessing.
 *
 * Written in Java on purpose: every method here overrides a Kotlin method whose parameter types
 * (List vs MutableList, a nullable Protocol) are a compile error away from being wrong, and a Java
 * override only has to match the erased signature.
 */
public class HttpTiming extends EventListener {

  /** One fresh listener per call: the timestamps belong to that call and to nothing else. */
  public static final Factory FACTORY = new Factory() {
    @Override public EventListener create(Call call) {
      return new HttpTiming();
    }
  };

  /**
   * OURS: WHAT THIS ATTEMPT DID BEFORE IT FAILED, WHICH IS WHAT THE RETRY RULE READS.
   *
   * {@code HttpWorkerApi.raw} may send again only when the request provably did not reach the
   * worker, and the listener is the only thing in the process that sees those moments. Three facts,
   * in the order they happen:
   *
   *   connected - a connection was acquired. A request cannot be written without one, so no
   *               connection means the failure was DNS, TCP or TLS, before the first byte;
   *   reused    - that connection came from the pool. A socket the server closed while it sat idle
   *               fails here, and it is the common case on a phone that changed networks;
   *   writeStarted - OkHttp began writing the request headers. Before this, nothing has been
   *               handed to the socket; after it, bytes may have gone and the client cannot tell.
   *
   * Thread-local because every event of a synchronous call fires on the calling thread, and one
   * client is shared by all of them.
   */
  private static final class Attempt {
    boolean connected;
    boolean reused;
    boolean writeStarted;
  }

  private static final ThreadLocal<Attempt> ATTEMPT = new ThreadLocal<>();

  private static Attempt attempt() {
    Attempt a = ATTEMPT.get();
    if (a == null) {
      a = new Attempt();
      ATTEMPT.set(a);
    }
    return a;
  }

  /** True when the attempt this thread just ran acquired a connection. Cleared at each callStart. */
  public static boolean hadConnection() {
    return attempt().connected;
  }

  /** True when that connection came from the pool rather than being built for this attempt. */
  public static boolean wasReused() {
    return attempt().reused;
  }

  /** True once OkHttp began writing the request. From here on, bytes may have left the process. */
  public static boolean requestWriteStarted() {
    return attempt().writeStarted;
  }

  private long t0;
  private long dns0;
  private long dns = -1;
  private long connect0;
  private long connect = -1;
  private long tls0;
  private long tls = -1;
  private long wroteAt;
  private long answeredAt;
  private long bodyDoneAt;
  private int code = -1;
  private boolean reused;
  private String path = "?";

  @Override public void callStart(Call call) {
    ATTEMPT.set(new Attempt());
    t0 = SystemClock.elapsedRealtime();
    try { path = call.request().url().encodedPath(); } catch (Throwable t) { path = "?"; }
  }

  @Override public void dnsStart(Call call, String domainName) {
    dns0 = SystemClock.elapsedRealtime();
  }

  @Override public void dnsEnd(Call call, String domainName, List<InetAddress> inetAddressList) {
    dns = SystemClock.elapsedRealtime() - dns0;
  }

  @Override public void connectStart(Call call, InetSocketAddress inetSocketAddress, Proxy proxy) {
    connect0 = SystemClock.elapsedRealtime();
  }

  @Override public void secureConnectStart(Call call) {
    tls0 = SystemClock.elapsedRealtime();
  }

  @Override public void secureConnectEnd(Call call, Handshake handshake) {
    tls = SystemClock.elapsedRealtime() - tls0;
  }

  @Override public void connectEnd(Call call, InetSocketAddress inetSocketAddress, Proxy proxy, Protocol protocol) {
    connect = SystemClock.elapsedRealtime() - connect0;
  }

  @Override public void connectionAcquired(Call call, Connection connection) {
    /* THE FACTS THE RETRY RULE READS: from here on, bytes of the request can be written. */
    Attempt a = attempt();
    a.connected = true;
    a.reused = connect < 0;
    /* a connection this call did not have to build: connect never started, so it stays -1 */
    reused = connect < 0;
  }

  @Override public void requestHeadersStart(Call call) {
    /* before this line nothing has been handed to the socket */
    attempt().writeStarted = true;
  }

  @Override public void requestHeadersEnd(Call call, Request request) {
    wroteAt = SystemClock.elapsedRealtime();
  }

  @Override public void responseHeadersStart(Call call) {
    answeredAt = SystemClock.elapsedRealtime();
  }

  @Override public void responseHeadersEnd(Call call, okhttp3.Response response) {
    /* THE NUMBER ITSELF, not just the fact that something answered. */
    try { code = response.code(); } catch (Throwable t) { code = -1; }
  }

  @Override public void responseBodyEnd(Call call, long byteCount) {
    bodyDoneAt = SystemClock.elapsedRealtime();
  }

  @Override public void callEnd(Call call) {
    /* nothing was written, so there is no round trip to describe; callFailed covers that case */
    if (wroteAt == 0L) return;
    long now = SystemClock.elapsedRealtime();
    long server = answeredAt > 0L ? answeredAt - wroteAt : -1L;
    long body = (answeredAt > 0L && bodyDoneAt >= answeredAt) ? bodyDoneAt - answeredAt : -1L;

    StringBuilder sb = new StringBuilder("http ");
    sb.append(call.request().method()).append(' ').append(path);
    /* THE STATUS, ALWAYS. This used to print " ok" for any answer whose headers had arrived, so a
       404 and a 200 read the same in every trace: a missing media file looked like "the route
       answered 200 with an empty body" for an hour tonight, and the fix was chased in the worker
       instead of in the client. `ok` only when the code could not be read at all. */
    if (answeredAt > 0L) sb.append(code > 0 ? " " + code : " ok");
    else sb.append(" no-answer");
    if (dns >= 0) sb.append(" dns=").append(dns).append("ms");
    if (connect >= 0) sb.append(" tcp=").append(connect - Math.max(tls, 0L)).append("ms");
    if (tls >= 0) sb.append(" tls=").append(tls).append("ms");
    if (server >= 0) sb.append(" srv=").append(server).append("ms");
    if (body >= 0) sb.append(" body=").append(body).append("ms");
    sb.append(" tot=").append(now - t0).append("ms");
    sb.append(reused ? " reused" : " new");
    Trace.mark(sb.toString());
  }

  @Override public void callFailed(Call call, IOException ioe) {
    long total = SystemClock.elapsedRealtime() - t0;
    StringBuilder sb = new StringBuilder("http ");
    sb.append(call.request().method()).append(' ').append(path);
    sb.append(" FAILED ").append(total).append("ms ");
    if (dns >= 0) sb.append("dns=").append(dns).append("ms ");
    if (connect >= 0) sb.append("tcp=").append(connect).append("ms ");
    sb.append(ioe.getClass().getSimpleName());
    String m = ioe.getMessage();
    if (m != null && !m.trim().isEmpty()) sb.append(": ").append(m.length() > 80 ? m.substring(0, 80) : m);
    Trace.mark(sb.toString());
  }
}
