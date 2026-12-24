package org.thoughtcrime.securesms.database.loaders;

import android.content.Context;
import android.database.Cursor;

import org.thoughtcrime.securesms.database.MediaTable;
import org.thoughtcrime.securesms.database.SignalDatabase;
import org.thoughtcrime.securesms.util.AbstractCursorLoader;

/**
 * OURS. The one place the media overview asks "which rows does this page show".
 *
 * It was a stand-in: the ported activity only used its [MediaType] enum, and nothing answered a
 * query. Their own MediaLoader was a cursor loader over the same table, so the mapping lives here -
 * one method per type, all of them [MediaTable]'s own queries, none of them written by hand.
 *
 * The four types are the four tabs of the overview plus ALL: gallery, documents, audio, links.
 */
public abstract class MediaLoader extends AbstractCursorLoader {

  MediaLoader(Context context) {
    super(context);
  }

  public enum MediaType {
    GALLERY,
    DOCUMENT,
    AUDIO,
    LINK,
    ALL
  }

  /** The rows of one tab, in the order the toolbar asked for. */
  public static Cursor cursor(long threadId, MediaType type, MediaTable.Sorting sorting, int limit, int offset) {
    switch (type) {
      case GALLERY:  return SignalDatabase.media().getGalleryMediaForThread(threadId, sorting, limit, offset);
      case DOCUMENT: return SignalDatabase.media().getDocumentMediaForThread(threadId, sorting, limit, offset);
      case AUDIO:    return SignalDatabase.media().getAudioMediaForThread(threadId, sorting, limit, offset);
      case LINK:     return SignalDatabase.media().getLinkMediaForThread(threadId, sorting, limit, offset);
      case ALL:
      default:       return SignalDatabase.media().getAllMediaForThread(threadId, sorting, limit, offset);
    }
  }

  /** How many rows that tab holds, for the empty state and the "storage used" line. */
  public static int count(long threadId, MediaType type) {
    switch (type) {
      case GALLERY:  return SignalDatabase.media().getGalleryMediaCountForThread(threadId);
      case DOCUMENT: return SignalDatabase.media().getDocumentMediaCountForThread(threadId);
      case AUDIO:    return SignalDatabase.media().getAudioMediaCountForThread(threadId);
      case LINK:     return SignalDatabase.media().getLinkMediaCountForThread(threadId);
      case ALL:
      default:       return SignalDatabase.media().getAllMediaCountForThread(threadId);
    }
  }
}
