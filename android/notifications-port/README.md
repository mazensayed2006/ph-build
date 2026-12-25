# Their `notifications` package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their `org.thoughtcrime.securesms.notifications` package: **33 of its 33 files, 5,807 of its 5,807 lines**. Nothing here is drawn, rewritten or approximated.

## Where it sits

`android/notifications-port/org/thoughtcrime/securesms/notifications/`, their own package path, following the rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/` directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles. No file outside this directory is touched.

## What it is

Their notification stack: `NotificationChannels` and the per-conversation channels, the v2 builder, factory, item, conversation, state and thumbnails, `DefaultMessageNotifier`, the notification profiles, the reply and mark-read receivers, `NotificationCancellationHelper`, `SlowNotificationHeuristics`, `UnregisteredNotifier`, `TurnOnNotificationsBottomSheet`, the ids and the device specific config.

## The files

| file | lines |
| --- | --- |
| `DeleteNotificationReceiver.java` | 46 |
| `DeviceSpecificNotificationConfig.kt` | 93 |
| `DoNotDisturbUtil.java` | 156 |
| `LocaleChangedReceiver.java` | 16 |
| `MarkReadReceiver.java` | 131 |
| `MessageNotifier.java` | 49 |
| `NotificationCancellationHelper.java` | 229 |
| `NotificationChannels.java` | 887 |
| `NotificationIds.kt` | 66 |
| `OptimizedMessageNotifier.java` | 175 |
| `RemoteReplyReceiver.java` | 124 |
| `ReplyMethod.java` | 19 |
| `RestoreNotificationsReceiver.kt` | 20 |
| `SlowNotificationHeuristics.kt` | 268 |
| `TurnOnNotificationsBottomSheet.kt` | 210 |
| `UnregisteredNotifier.kt` | 61 |
| `VitalsViewModel.kt` | 117 |
| `profiles/NotificationProfile.kt` | 34 |
| `profiles/NotificationProfileId.kt` | 29 |
| `profiles/NotificationProfileSchedule.kt` | 82 |
| `profiles/NotificationProfiles.kt` | 115 |
| `v2/ConversationId.kt` | 36 |
| `v2/DefaultMessageNotifier.kt` | 438 |
| `v2/InChatNotificationSoundSuppressor.kt` | 23 |
| `v2/NotificationBuilder.kt` | 549 |
| `v2/NotificationConversation.kt` | 228 |
| `v2/NotificationExtensions.kt` | 101 |
| `v2/NotificationFactory.kt` | 513 |
| `v2/NotificationItem.kt` | 439 |
| `v2/NotificationPendingIntentHelper.kt` | 31 |
| `v2/NotificationState.kt` | 110 |
| `v2/NotificationStateProvider.kt` | 246 |
| `v2/NotificationThumbnails.kt` | 166 |

## Declared edits

20 lines in 10 files. Every other file in this directory is byte identical to their source, copyright headers included, as every earlier port here keeps them.

- 11 import lines: their `org.thoughtcrime.securesms.R` and `org.thoughtcrime.securesms.BuildConfig` are this app's `com.devicehealth.app.R` and `com.devicehealth.app.BuildConfig`, because this app has one of each.
- 9 resource references: keys that carried their brand in the name, renamed. `RESOURCES.md` lists them under the new names for the res stage.

| file | line | theirs | here |
| --- | --- | --- | --- |
| `NotificationChannels.java` | 31 | `import org.thoughtcrime.securesms.BuildConfig;` | `import com.devicehealth.app.BuildConfig;` |
| `NotificationChannels.java` | 32 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `NotificationChannels.java` | 641 | `NotificationChannel joinEvents                     = new NotificationChannel(JOIN_EVENTS, context.getString(R.string.NotificationChannel_contact_joined_signal), NotificationManager.IMPORTANCE_DEFAULT);` | `NotificationChannel joinEvents                     = new NotificationChannel(JOIN_EVENTS, context.getString(R.string.NotificationChannel_contact_joined), NotificationManager.IMPORTANCE_DEFAULT);` |
| `TurnOnNotificationsBottomSheet.kt` | 44 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `UnregisteredNotifier.kt` | 17 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `UnregisteredNotifier.kt` | 48 | `.setSmallIcon(R.drawable.ic_signal_logo_large)` | `.setSmallIcon(R.drawable.ic_app_logo_large)` |
| `profiles/NotificationProfiles.kt` | 11 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/DefaultMessageNotifier.kt` | 18 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/DefaultMessageNotifier.kt` | 220 | `context = ContextThemeWrapper(context, R.style.TextSecure_LightTheme),` | `context = ContextThemeWrapper(context, R.style.AppTheme_LightTheme),` |
| `v2/NotificationBuilder.kt` | 20 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/NotificationBuilder.kt` | 547 | `ReplyMethod.SecureMessage -> R.string.MessageNotifier_signal_message` | `ReplyMethod.SecureMessage -> R.string.MessageNotifier_new_message` |
| `v2/NotificationConversation.kt` | 13 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/NotificationConversation.kt` | 52 | `context.getString(R.string.SingleRecipientNotificationBuilder_signal)` | `context.getString(R.string.SingleRecipientNotificationBuilder_app_name)` |
| `v2/NotificationConversation.kt` | 95 | `return context.getString(R.string.SingleRecipientNotificationBuilder_signal)` | `return context.getString(R.string.SingleRecipientNotificationBuilder_app_name)` |
| `v2/NotificationExtensions.kt` | 16 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/NotificationFactory.kt` | 24 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/NotificationFactory.kt` | 398 | `context.getString(R.string.SingleRecipientNotificationBuilder_signal)` | `context.getString(R.string.SingleRecipientNotificationBuilder_app_name)` |
| `v2/NotificationFactory.kt` | 447 | `setContentText(context.getString(R.string.MessageNotifier_verify_to_continue_messaging_on_signal))` | `setContentText(context.getString(R.string.MessageNotifier_verify_to_continue_messaging))` |
| `v2/NotificationItem.kt` | 16 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/NotificationItem.kt` | 123 | `context.getString(R.string.SingleRecipientNotificationBuilder_signal)` | `context.getString(R.string.SingleRecipientNotificationBuilder_app_name)` |

### The renamed resource keys

| their key | here | what their string or resource says |
| --- | --- | --- |
| `NotificationChannel_contact_joined_signal` | `NotificationChannel_contact_joined` | "Contact joined Signal" |
| `ic_signal_logo_large` | `ic_app_logo_large` | drawable, their app logo |
| `TextSecure_LightTheme` | `AppTheme_LightTheme` | style, their light theme (their res, `TextSecure.LightTheme`) |
| `MessageNotifier_signal_message` | `MessageNotifier_new_message` | "Signal Message" |
| `SingleRecipientNotificationBuilder_signal` | `SingleRecipientNotificationBuilder_app_name` | "Signal" |
| `MessageNotifier_verify_to_continue_messaging_on_signal` | `MessageNotifier_verify_to_continue_messaging` | "Verify to continue messaging on Signal." |

## Brand

Nothing user facing inside the code still names their brand. Every brand-bearing key was renamed (table above), and the string bodies live in `res`, outside this package. Their channel ids (`messages`, `contact_<id>`, `messages_<id>`) carry no brand and stay as theirs.

## What it resolves against today

548 imports in all. 247 are platform (android, androidx, java, kotlin). 10 are third party libraries. 191 resolve to their code that is already somewhere in this tree.

## What is still missing

99 imports point at their code that is not in this tree yet (one of them is this app's own generated `R`, which the tree does not hold as a source file).

| area | classes | examples |
| --- | --- | --- |
| `org.thoughtcrime.securesms` | 44 | AppSettingsActivity, AvatarColor, AvatarGradientColors, BodyRangeList, BubbleState |
| `org.signal.core` | 9 | DayNightPreviews, R, asListContains, isBetween, mutable |
| `org.signal.remoteconfig` | 1 | RemoteConfig |
| `org.signal.storage` | 1 | NotificationProfileValues |

`NotificationChannels` builds on their `org.thoughtcrime.securesms.util` helpers and on `org.signal.core.ui`; `NotificationFactory` and `NotificationBuilder` reach into their recipients, groups, stories and avatar layers; `DefaultMessageNotifier` needs their database and their notification profile store. None of those is in this tree yet.

## Resources

Every resource reference that resolves through this app's `R` is listed in `RESOURCES.md` next to this file, under the names this port uses.

## Duplicates

None. No file in this directory has a byte-identical copy anywhere else in the tree.

## Deployer steps

1. Add `../notifications-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`, in the same step as this package's dependency set, per the wiring order in `MERGE-NOTES.md`.

## It does not compile in this tree yet

It is this layer without the layers it stands on, so it cannot compile. That is why it sits outside the source sets, the rule this repo already follows for every ported package.
