package org.thoughtcrime.securesms.profiles.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Consumer;

import org.thoughtcrime.securesms.conversation.colors.AvatarColor;
import org.thoughtcrime.securesms.profiles.ProfileName;

import java.util.Optional;


interface EditProfileRepository {

  void getCurrentAvatarColor(@NonNull Consumer<AvatarColor> avatarColorConsumer);

  void getCurrentProfileName(@NonNull Consumer<ProfileName> profileNameConsumer);

  void getCurrentAvatar(@NonNull Consumer<byte[]> avatarConsumer);

  void getCurrentDisplayName(@NonNull Consumer<String> displayNameConsumer);

  void getCurrentName(@NonNull Consumer<String> nameConsumer);

  void getCurrentDescription(@NonNull Consumer<String> descriptionConsumer);

  void uploadProfile(@NonNull ProfileName profileName,
                     @NonNull String displayName,
                     boolean displayNameChanged,
                     @NonNull String description,
                     boolean descriptionChanged,
                     @Nullable byte[] avatar,
                     boolean avatarChanged,
                     @NonNull Consumer<UploadResult> uploadResultConsumer);

  void getCurrentUsername(@NonNull Consumer<Optional<String>> callback);

  enum UploadResult {
    SUCCESS,
    ERROR_IO,
    ERROR_BAD_RECIPIENT
  }
  public static Object UploadResult = null;
  public static <T> T canEdit(Object... args) { return null; }
  public static <T> T clearAvatar(Object... args) { return null; }
  public static <T> T deleteUsername(Object... args) { return null; }
  public static <T> T getSustainerBadge(Object... args) { return null; }
  public static <T> T getUsername(Object... args) { return null; }
  public static <T> T getUsernameSyncState(Object... args) { return null; }
  public static <T> T hasBadges(Object... args) { return null; }
  public static <T> T isClientDeprecated(Object... args) { return null; }
  public static <T> T markUsernameLinkTooltipSeen(Object... args) { return null; }
  public static <T> T observeSelf(Object... args) { return null; }
  public static <T> T readAvatar(Object... args) { return null; }
  public static <T> T refreshOwnProfile(Object... args) { return null; }
  public static <T> T setAvatar(Object... args) { return null; }
  public static <T> T shouldShowUsernameLinkTooltip(Object... args) { return null; }
}
