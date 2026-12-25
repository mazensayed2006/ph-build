package org.signal.debuglogsviewer;

import android.webkit.WebView;

import java.util.function.Consumer;

/**
 * OURS. A stand-in for their DebugLogsViewer, which was not carried over.
 *
 * Their version is the small bridge between the debug-log screen and the web view that renders the
 * log: it hands the page its lines and drives the page's own search and filter. This build keeps no
 * log to show - the repository that collected one is a stand-in too - so every call here does
 * nothing and the screen shows an empty page.
 */
public final class DebugLogsViewer {

  private DebugLogsViewer() {}

  public static void initWebView(WebView webView, Object owner, Runnable onReady) {}

  public static void appendLines(WebView webView, String lines) {}

  public static String readLogs(WebView webView) { return ""; }

  public static void onSearch(WebView webView) {}
  public static void onSearchUp(WebView webView) {}
  public static void onSearchDown(WebView webView) {}
  public static void onSearchClose(WebView webView) {}
  public static void onSearchInput(WebView webView, String query) {}
  public static void onToggleCaseSensitive(WebView webView) {}

  public static void onFilter(WebView webView) {}
  public static void onFilterClose(WebView webView) {}
  public static void onFilterLevel(WebView webView, String levels) {}

  public static void scrollToTop(WebView webView) {}
  public static void scrollToBottom(WebView webView) {}

  public static void getSearchPosition(WebView webView, Consumer<String> callback) {
    callback.accept("");
  }
  public static <T> T appendLines(Object... args) { return null; }
  public static <T> T getSearchPosition(Object... args) { return null; }
  public static <T> T initWebView(Object... args) { return null; }
  public static <T> T onFilter(Object... args) { return null; }
  public static <T> T onFilterClose(Object... args) { return null; }
  public static <T> T onFilterLevel(Object... args) { return null; }
  public static <T> T onSearch(Object... args) { return null; }
  public static <T> T onSearchClose(Object... args) { return null; }
  public static <T> T onSearchDown(Object... args) { return null; }
  public static <T> T onSearchInput(Object... args) { return null; }
  public static <T> T onSearchUp(Object... args) { return null; }
  public static <T> T onToggleCaseSensitive(Object... args) { return null; }
  public static <T> T readLogs(Object... args) { return null; }
  public static <T> T scrollToBottom(Object... args) { return null; }
  public static <T> T scrollToTop(Object... args) { return null; }
}
