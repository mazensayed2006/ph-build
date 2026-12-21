/* OURS, not theirs.

   Their app-settings tree navigates with Safe Args classes generated from a navigation graph. This
   app installs no graph for that tree, so the generated classes do not exist. This object answers the
   calls their code makes: each function returns the arguments their destination would read, under a
   name of our own. `actionId` is 0 on purpose - `safeNavigate` checks for the action before
   navigating and logs a missing one instead of crashing, so a call here does nothing rather than
   throwing.
 */
package org.thoughtcrime.securesms.components.settings.app

import android.os.Bundle
import androidx.navigation.NavDirections
import org.signal.donations.InAppPaymentType

object AppSettingsFragmentDirections {

  fun actionDirectToLocalBackupsFragment(): AppSettingsDirection = AppSettingsDirection("local_backups")

  fun actionDirectToBackupsPreferenceFragment(): AppSettingsDirection = AppSettingsDirection("backups_preference")

  fun actionDirectToHelpFragment(): AppSettingsDirection = AppSettingsDirection("help")

  fun actionDirectToEditProxyFragment(): AppSettingsDirection = AppSettingsDirection("edit_proxy")

  fun actionDirectToNotificationsSettingsFragment(): AppSettingsDirection = AppSettingsDirection("notifications_settings")

  fun actionDirectToChangeNumberFragment(): AppSettingsDirection = AppSettingsDirection("change_number")

  fun actionDirectToManageDonations(): AppSettingsDirection = AppSettingsDirection("manage_donations")

  fun actionDirectToChatsSettingsFragment(): AppSettingsDirection = AppSettingsDirection("chats_settings")

  fun actionDirectToNotificationProfiles(): AppSettingsDirection = AppSettingsDirection("notification_profiles")

  fun actionDirectToCreateNotificationProfiles(): AppSettingsDirection = AppSettingsDirection("create_notification_profile")

  fun actionDirectToNotificationProfileDetails(profileId: Long): AppSettingsDirection =
    AppSettingsDirection("notification_profile_details").setProfileId(profileId)

  fun actionDirectToPrivacy(): AppSettingsDirection = AppSettingsDirection("privacy")

  fun actionDirectToDevices(): AppSettingsDirection = AppSettingsDirection("devices")

  fun actionDirectToUsernameLinkSettings(): AppSettingsDirection = AppSettingsDirection("username_link_settings")

  fun actionDirectToUsernameRecovery(): AppSettingsDirection = AppSettingsDirection("username_recovery")

  fun actionDirectToRemoteBackupsSettingsFragment(): AppSettingsDirection = AppSettingsDirection("remote_backups_settings")

  fun actionDirectToChatFoldersFragment(): AppSettingsDirection = AppSettingsDirection("chat_folders")

  fun actionDirectToCreateFoldersFragment(folderId: Long, threadIds: LongArray): AppSettingsDirection =
    AppSettingsDirection("create_folders").setFolder(folderId, threadIds)

  fun actionDirectToBackupsSettingsFragment(): AppSettingsDirection = AppSettingsDirection("backups_settings")

  fun actionDirectToInviteFragment(): AppSettingsDirection = AppSettingsDirection("invite")

  fun actionDirectToStoragePreferenceFragment(): AppSettingsDirection = AppSettingsDirection("storage_preference")

  fun actionDirectToAccountSettingsFragment(): AppSettingsDirection = AppSettingsDirection("account_settings")

  fun actionDirectToLinkedDeviceAccountSettingsFragment(): AppSettingsDirection = AppSettingsDirection("linked_device_account_settings")

  fun actionAppSettingsFragmentToStoryPrivacySettings(titleId: Int): AppSettingsDirection =
    AppSettingsDirection("story_privacy_settings").setTitleId(titleId)
}

class AppSettingsDirection(private val routeName: String) : NavDirections {

  private val bundle: Bundle = Bundle()

  override val actionId: Int = 0

  override val arguments: Bundle get() = bundle

  fun setTriggerUpdateFlow(value: Boolean): AppSettingsDirection = apply { bundle.putBoolean("triggerUpdateFlow", value) }

  fun setStartCategoryIndex(value: Int): AppSettingsDirection = apply { bundle.putInt("startCategoryIndex", value) }

  fun setDirectToCheckoutType(value: InAppPaymentType): AppSettingsDirection = apply { bundle.putString("directToCheckoutType", value.name) }

  fun setForQuickRestore(value: Boolean): AppSettingsDirection = apply { bundle.putBoolean("forQuickRestore", value) }

  fun setLaunchCheckoutFlow(value: Boolean): AppSettingsDirection = apply { bundle.putBoolean("launchCheckoutFlow", value) }

  internal fun setProfileId(value: Long): AppSettingsDirection = apply { bundle.putLong("profileId", value) }

  internal fun setFolder(folderId: Long, threadIds: LongArray): AppSettingsDirection = apply {
    bundle.putLong("folderId", folderId)
    bundle.putLongArray("threadIds", threadIds)
  }

  internal fun setTitleId(value: Int): AppSettingsDirection = apply { bundle.putInt("titleId", value) }

  override fun toString(): String = "AppSettingsDirection($routeName)"
}
