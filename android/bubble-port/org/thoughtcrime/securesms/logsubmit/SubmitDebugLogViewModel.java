package org.thoughtcrime.securesms.logsubmit;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import io.reactivex.rxjava3.core.Observable;

/**
 * OURS. A stand-in for their SubmitDebugLogViewModel, which was not carried over.
 *
 * Their version collects the log, follows the upload and reports progress to the debug-log screen.
 * This build collects no log and uploads nowhere, so the screen opens, shows an empty page, and
 * every action here answers with nothing.
 */
public class SubmitDebugLogViewModel extends ViewModel {

  public enum Mode { LOADING, NORMAL, SUBMITTING }

  public enum Event { FILE_SAVE_SUCCESS, FILE_SAVE_ERROR }

  private final MutableLiveData<Mode>    mode              = new MutableLiveData<>(Mode.NORMAL);
  private final MutableLiveData<Event>   events            = new MutableLiveData<>();
  private final MutableLiveData<Long>    slowPrefixWarning = new MutableLiveData<>();

  public @NonNull LiveData<Mode> getMode() {
    return mode;
  }

  public @NonNull LiveData<Event> getEvents() {
    return events;
  }

  public @NonNull LiveData<Long> getSlowPrefixWarning() {
    return slowPrefixWarning;
  }

  public @NonNull Observable<List<String>> getLogLinesObservable() {
    return Observable.just(Collections.emptyList());
  }

  public @NonNull LiveData<Optional<String>> onSubmitClicked(@NonNull String logLines) {
    return new MutableLiveData<>(Optional.empty());
  }

  public void onDiskSaveLocationReady(@NonNull Uri uri) {
  }

  public static class Factory implements ViewModelProvider.Factory {

    @NonNull @Override @SuppressWarnings("unchecked")
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      return (T) new SubmitDebugLogViewModel();
    }
  }
  public static Object Event = null;
  public static Object Mode = null;
  public static <T> T Factory(Object... args) { return null; }
  public SubmitDebugLogViewModel(Object... args) { }
}
