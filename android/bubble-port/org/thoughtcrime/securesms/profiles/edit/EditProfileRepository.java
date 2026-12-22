package org.thoughtcrime.securesms.profiles.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Consumer;

import org.thoughtcrime.securesms.conversation.colors.AvatarColor;
import org.thoughtcrime.securesms.profiles.ProfileName;

import java.util.Optional;


interface EditProfileRepository {

  default void getCurrentAvatarColor(@NonNull Consumer<AvatarColor> avatarColorConsumer) { }

  default void getCurrentProfileName(@NonNull Consumer<ProfileName> profileNameConsumer) { }

  default void getCurrentAvatar(@NonNull Consumer<byte[]> avatarConsumer) { }

  default void getCurrentDisplayName(@NonNull Consumer<String> displayNameConsumer) { }

  default void getCurrentName(@NonNull Consumer<String> nameConsumer) { }

  default void getCurrentDescription(@NonNull Consumer<String> descriptionConsumer) { }

  default void uploadProfile(@NonNull ProfileName profileName,
                     @NonNull String displayName,
                     boolean displayNameChanged,
                     @NonNull String description,
                     boolean descriptionChanged,
                     @Nullable byte[] avatar,
                     boolean avatarChanged,
                     @NonNull Consumer<UploadResult> uploadResultConsumer) { }

  default void getCurrentUsername(@NonNull Consumer<Optional<String>> callback) { }

  enum UploadResult {
    SUCCESS,
    ERROR_IO,
    ERROR_BAD_RECIPIENT
  }
}
