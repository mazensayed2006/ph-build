package org.thoughtcrime.securesms.longmessage;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * OURS. The message the long-message screen draws, loaded off the main thread.
 *
 * It was a stand-in whose getMessage() returned null and whose Factory threw: the screen is opened
 * from the conversation's "read more" row (ConversationFragment.kt:4167), so every tap on a long
 * message crashed on the view model instead of showing the text.
 *
 * The load is one indexed read by id, and it does not belong on the thread drawing the sheet, so it
 * runs on its own executor and posts the answer: the screen binds nothing until the value arrives,
 * and the empty case is the branch it already has ("unable to find message").
 */
public class LongMessageViewModel extends ViewModel {

  /** One thread for every open of this screen: the reads are short and never run at the same time. */
  private static final Executor LOAD = Executors.newSingleThreadExecutor();

  private final MutableLiveData<Optional<LongMessage>> message = new MutableLiveData<>();

  private LongMessageViewModel(long messageId, @NonNull LongMessageRepository repository) {
    LOAD.execute(() -> message.postValue(repository.getMessage(messageId)));
  }

  public @NonNull LiveData<Optional<LongMessage>> getMessage() {
    return message;
  }

  /** Theirs: how the screen hands the application, repository, message and type to the view model. */
  public static class Factory implements ViewModelProvider.Factory {

    private final LongMessageRepository repository;
    private final long                  messageId;
    private final boolean               isMms;

    public Factory(@NonNull Application application,
                   @NonNull LongMessageRepository repository,
                   long messageId,
                   boolean isMms) {
      this.repository = repository;
      this.messageId  = messageId;
      this.isMms      = isMms;
    }

    @Override
    public @NonNull <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      if (modelClass.isAssignableFrom(LongMessageViewModel.class)) {
        /* this tree has one merged message table: the id finds the row whether the caller called it
           an SMS or an MMS, so `isMms` is carried for their signature and decides nothing here */
        return modelClass.cast(new LongMessageViewModel(messageId, repository));
      }

      throw new IllegalArgumentException("Unknown ViewModel class: " + modelClass.getName());
    }
  }
}
