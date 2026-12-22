package org.thoughtcrime.securesms.preferences;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

/**
 * OURS. A stand-in for BackupsPreferenceViewModel, which this tree does not carry.
 *
 * Theirs answers whether backups are on, which the settings screen uses to choose the card it shows.
 * The shape is theirs; nothing is read yet.
 */
public class BackupsPreferenceViewModel extends ViewModel {

  public @NonNull LiveData<Boolean> getBackupsEnabled() { return null; }

  public void refreshBackupStatus() { }

  /** Theirs: the provider builds this one with no arguments. */
  public static class Factory implements ViewModelProvider.Factory {

    @Override
    public @NonNull <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      throw new UnsupportedOperationException("the backups screen keeps no view model yet");
    }
  }
}
