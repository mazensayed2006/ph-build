package com.devicehealth.app;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * OURS. The profile, written to the account row on our worker.
 *
 * Signal keeps a profile as a separate object: the name and about are sealed with a profile key, the
 * avatar is uploaded to a CDN, and the whole thing is signed with a zkgroup credential the server can
 * verify. This app has no Signal server, and its bridge verifies nothing: it answers 404 to every
 * `/v1/profile/...` (`src/bridge.js`). So a "profile" here is what the app already treats as one -
 * the account row: `display_name` and `avatar_key` on `users`, read by `/api/me` and painted in the
 * chat header, the peer profile and the dashboard.
 *
 * These are the same two calls the native screens make (`NativeAccount`, `NativeProfile`):
 *
 *   POST /api/me {displayName}        the name, sealed by the worker (api.js, POST /api/me)
 *   POST /api/upload <bytes>          -> {key}   (api.js, /api/upload)
 *   POST /api/account/avatar {key}    the picture, "" removes it (api.js, /api/account/avatar)
 *
 * The token is the session the rest of the app uses, read through the same store the native client
 * reads (`PrefsTokenStore`: the page's `ph_t`, then `ph`/`token`), and the base is `ph`/`base` with
 * the build's own origin as the fallback. Nothing is stored here.
 *
 * A refusal throws IOException with the worker's own sentence, because every caller of this
 * (ProfileUtil's three entry points, the upload job, the edit-profile screens) decides what to tell
 * the user by whether it threw - and an upload that quietly "succeeded" while the row never changed
 * is the one outcome this must never produce.
 */
public final class WorkerProfile {

  private static final int TIMEOUT_MS = 20000;

  private WorkerProfile() {}

  /**
   * Writes the profile to the worker.
   *
   * @param displayName the name to store, or null/empty to leave it alone
   * @param keepAvatar  true when the avatar on the worker must stay as it is
   * @param avatar      the picture's bytes when it is being set; null or empty removes it
   * @param avatarType  the picture's content type, for example image/jpeg
   */
  public static void push(Context context,
                          String displayName,
                          boolean keepAvatar,
                          byte[] avatar,
                          String avatarType) throws IOException {
    if (context == null) throw new IOException("no context for the profile upload");
    Context app = context.getApplicationContext();

    com.devicehealth.app.net.PrefsTokenStore store =
        new com.devicehealth.app.net.PrefsTokenStore(app, "ph");
    String token = store.token();
    if (token == null || token.length() < 10) {
      throw new IOException("no session: the profile is the worker's account row and there is no token to write it with");
    }
    String base = store.baseUrl();
    if (base == null || base.isEmpty()) base = Endpoints.base();
    if (!base.endsWith("/")) base = base + "/";

    if (displayName != null && !displayName.trim().isEmpty()) {
      JSONObject body = new JSONObject();
      try {
        body.put("displayName", displayName.trim());
      } catch (Exception e) {
        throw new IOException("the name could not be put in the request", e);
      }
      postJson(base + "api/me", token, body);
    }

    if (!keepAvatar) {
      if (avatar != null && avatar.length > 0) {
        String key = upload(base, token, avatar, avatarType);
        JSONObject body = new JSONObject();
        try {
          body.put("key", key);
        } catch (Exception e) {
          throw new IOException("the avatar key could not be put in the request", e);
        }
        postJson(base + "api/account/avatar", token, body);
      } else {
        /* an empty key is how the worker clears the picture: it stores `key || null` */
        JSONObject body = new JSONObject();
        try {
          body.put("key", "");
        } catch (Exception ignored) {
        }
        postJson(base + "api/account/avatar", token, body);
      }
    }
  }

  /** POST /api/upload, the raw bytes as the body. Answers the stored key. */
  private static String upload(String base, String token, byte[] bytes, String type) throws IOException {
    String ct = (type == null || type.isEmpty()) ? "image/jpeg" : type;
    HttpURLConnection c = (HttpURLConnection) new URL(base + "api/upload").openConnection();
    try {
      c.setRequestMethod("POST");
      c.setConnectTimeout(TIMEOUT_MS);
      c.setReadTimeout(TIMEOUT_MS * 3);
      c.setDoOutput(true);
      c.setRequestProperty("Authorization", "Bearer " + token);
      c.setRequestProperty("content-type", ct);
      c.setFixedLengthStreamingMode(bytes.length);
      OutputStream out = c.getOutputStream();
      try {
        out.write(bytes);
      } finally {
        out.close();
      }
      String text = read(c);
      JSONObject o = new JSONObject(text);
      String key = o.optString("key", "");
      if (key.isEmpty()) throw new IOException("the worker stored no key for the avatar: " + text);
      return key;
    } catch (IOException e) {
      throw e;
    } catch (Exception e) {
      throw new IOException("the avatar upload failed: " + e.getMessage(), e);
    } finally {
      c.disconnect();
    }
  }

  /** POST a small JSON body and refuse on anything that is not 2xx, with the worker's own words. */
  private static void postJson(String url, String token, JSONObject body) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    try {
      c.setRequestMethod("POST");
      c.setConnectTimeout(TIMEOUT_MS);
      c.setReadTimeout(TIMEOUT_MS);
      c.setDoOutput(true);
      c.setRequestProperty("Authorization", "Bearer " + token);
      c.setRequestProperty("content-type", "application/json; charset=utf-8");
      byte[] payload = body.toString().getBytes("UTF-8");
      c.setFixedLengthStreamingMode(payload.length);
      OutputStream out = c.getOutputStream();
      try {
        out.write(payload);
      } finally {
        out.close();
      }
      int code = c.getResponseCode();
      if (code >= 200 && code < 300) {
        read(c);
        return;
      }
      String text = read(c);
      String why = text;
      try {
        String e = new JSONObject(text).optString("error", "");
        if (!e.isEmpty()) why = e;
      } catch (Exception ignored) {
      }
      throw new IOException("the worker refused the profile (" + code + "): " + why);
    } finally {
      c.disconnect();
    }
  }

  private static String read(HttpURLConnection c) {
    try {
      InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
      if (in == null) return "";
      ByteArrayOutputStream bo = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
      in.close();
      return new String(bo.toByteArray(), "UTF-8");
    } catch (Exception e) {
      return "";
    }
  }
}
