# OURS. The classes a layout names by hand.
#
# Android inflates a fully-qualified tag in a layout by looking the class up by name, so a class that
# only ever appears in XML has no reference R8 can see. With minify on, R8 deletes it, and the screen
# dies at inflate time with ClassNotFoundException - which is exactly the failure the media overview
# hit on a release build.
#
# Two layers of protection:
#  1. the two standard rules below keep every view that has the constructors a layout needs, whatever
#     package it is in (the platform's, ours, and a library's);
#  2. an explicit keep per view class this tree declares in a layout, so a class whose constructors do
#     not match the pattern still survives.
#
# Nothing here is a substitute for the class existing: a keep rule keeps a class, it cannot create one.

# 1) any view a layout can build
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# 2) this app's own views, by package (the patterns above cover them; this is the belt to that brace)
-keep class com.devicehealth.app.** extends android.view.View { *; }
-keep class org.thoughtcrime.securesms.** extends android.view.View { *; }
-keep class org.signal.** extends android.view.View { *; }

# 3) and each one by name, as the layouts spell it
-keep class org.signal.imageeditor.core.ImageEditorView { *; }
-keep class org.signal.mediasend.screens.edit.video.VideoEditorPlayButtonLayout { *; }
-keep class org.signal.video.VideoPlayer { *; }
-keep class org.thoughtcrime.securesms.avatar.view.AvatarView { *; }
-keep class org.thoughtcrime.securesms.badges.BadgeImageView { *; }
-keep class org.thoughtcrime.securesms.badges.gifts.GiftMessageView { *; }
-keep class org.thoughtcrime.securesms.components.AlbumThumbnailView { *; }
-keep class org.thoughtcrime.securesms.components.AlertView { *; }
-keep class org.thoughtcrime.securesms.components.AnimatingToggle { *; }
-keep class org.thoughtcrime.securesms.components.AudioView { *; }
-keep class org.thoughtcrime.securesms.components.AvatarImageView { *; }
-keep class org.thoughtcrime.securesms.components.BoldSelectionTabItem { *; }
-keep class org.thoughtcrime.securesms.components.BorderlessImageView { *; }
-keep class org.thoughtcrime.securesms.components.ButtonStripItemView { *; }
-keep class org.thoughtcrime.securesms.components.ClippedCardView { *; }
-keep class org.thoughtcrime.securesms.components.ComposeText { *; }
-keep class org.thoughtcrime.securesms.components.ControllableTabLayout { *; }
-keep class org.thoughtcrime.securesms.components.ControllableViewPager { *; }
-keep class org.thoughtcrime.securesms.components.ConversationItemFooter { *; }
-keep class org.thoughtcrime.securesms.components.ConversationItemThumbnail { *; }
-keep class org.thoughtcrime.securesms.components.ConversationScrollToView { *; }
-keep class org.thoughtcrime.securesms.components.ConversationSearchBottomBar { *; }
-keep class org.thoughtcrime.securesms.components.ConversationTypingView { *; }
-keep class org.thoughtcrime.securesms.components.DeliveryStatusView { *; }
-keep class org.thoughtcrime.securesms.components.DocumentView { *; }
-keep class org.thoughtcrime.securesms.components.ExpirationTimerView { *; }
-keep class org.thoughtcrime.securesms.components.FromTextView { *; }
-keep class org.thoughtcrime.securesms.components.HidingLinearLayout { *; }
-keep class org.thoughtcrime.securesms.components.InputAwareLayout { *; }
-keep class org.thoughtcrime.securesms.components.InputPanel { *; }
-keep class org.thoughtcrime.securesms.components.LabeledEditText { *; }
-keep class org.thoughtcrime.securesms.components.LinkPreviewView { *; }
-keep class org.thoughtcrime.securesms.components.MicrophoneRecorderView { *; }
-keep class org.thoughtcrime.securesms.components.NoAutofillEditText { *; }
-keep class org.thoughtcrime.securesms.components.OutlinedThumbnailView { *; }
-keep class org.thoughtcrime.securesms.components.PlaybackSpeedToggleTextView { *; }
-keep class org.thoughtcrime.securesms.components.ProgressCard { *; }
-keep class org.thoughtcrime.securesms.components.QuoteView { *; }
-keep class org.thoughtcrime.securesms.components.RemovableEditableMediaView { *; }
-keep class org.thoughtcrime.securesms.components.SelectionAwareEmojiEditText { *; }
-keep class org.thoughtcrime.securesms.components.SendButton { *; }
-keep class org.thoughtcrime.securesms.components.SharedContactView { *; }
-keep class org.thoughtcrime.securesms.components.SquareFrameLayout { *; }
-keep class org.thoughtcrime.securesms.components.ThumbnailView { *; }
-keep class org.thoughtcrime.securesms.components.TypingIndicatorView { *; }
-keep class org.thoughtcrime.securesms.components.WaveFormSeekBarView { *; }
-keep class org.thoughtcrime.securesms.components.compose.ActionModeTopBarView { *; }
-keep class org.thoughtcrime.securesms.components.emoji.AsciiEmojiView { *; }
-keep class org.thoughtcrime.securesms.components.emoji.EmojiEditText { *; }
-keep class org.thoughtcrime.securesms.components.emoji.EmojiImageView { *; }
-keep class org.thoughtcrime.securesms.components.emoji.EmojiKeyboardView { *; }
-keep class org.thoughtcrime.securesms.components.emoji.EmojiPageView { *; }
-keep class org.thoughtcrime.securesms.components.emoji.EmojiTextView { *; }
-keep class org.thoughtcrime.securesms.components.emoji.EmojiToggle { *; }
-keep class org.thoughtcrime.securesms.components.identity.UnverifiedBannerView { *; }
-keep class org.thoughtcrime.securesms.components.location.SignalMapView { *; }
-keep class org.thoughtcrime.securesms.components.menu.SignalBottomActionBar { *; }
-keep class org.thoughtcrime.securesms.components.registration.ActionCountDownButton { *; }
-keep class org.thoughtcrime.securesms.components.registration.VerificationCodeView { *; }
-keep class org.thoughtcrime.securesms.components.registration.VerificationPinKeyboard { *; }
-keep class org.thoughtcrime.securesms.components.transfercontrols.TransferControlView { *; }
-keep class org.thoughtcrime.securesms.components.voice.VoiceNotePlayerView { *; }
-keep class org.thoughtcrime.securesms.contacts.ContactChip { *; }
-keep class org.thoughtcrime.securesms.contacts.paged.ContactSearchView { *; }
-keep class org.thoughtcrime.securesms.conversation.AttachmentKeyboard { *; }
-keep class org.thoughtcrime.securesms.conversation.ConversationHeaderView { *; }
-keep class org.thoughtcrime.securesms.conversation.ConversationItem { *; }
-keep class org.thoughtcrime.securesms.conversation.ConversationItemBodyBubble { *; }
-keep class org.thoughtcrime.securesms.conversation.ConversationTitleView { *; }
-keep class org.thoughtcrime.securesms.conversation.ConversationUpdateItem { *; }
-keep class org.thoughtcrime.securesms.conversation.VoiceNoteDraftView { *; }
-keep class org.thoughtcrime.securesms.conversation.colors.ColorizerView { *; }
-keep class org.thoughtcrime.securesms.conversation.colors.ui.ChatColorPreviewView { *; }
-keep class org.thoughtcrime.securesms.conversation.colors.ui.custom.CustomChatColorGradientToolView { *; }
-keep class org.thoughtcrime.securesms.conversation.mutiselect.MultiselectRecyclerView { *; }
-keep class org.thoughtcrime.securesms.conversation.ui.payment.PaymentMessageView { *; }
-keep class org.thoughtcrime.securesms.conversation.v2.ConversationBannerView { *; }
-keep class org.thoughtcrime.securesms.conversation.v2.DisabledInputView { *; }
-keep class org.thoughtcrime.securesms.conversation.v2.items.SenderNameWithLabelView { *; }
-keep class org.thoughtcrime.securesms.conversation.v2.items.ShrinkWrapLinearLayout { *; }
-keep class org.thoughtcrime.securesms.conversation.v2.items.V2ConversationItemLayout { *; }
-keep class org.thoughtcrime.securesms.conversation.v2.items.V2ConversationItemThumbnail { *; }
-keep class org.thoughtcrime.securesms.conversationlist.ConversationListItem { *; }
-keep class org.thoughtcrime.securesms.groups.memberlabel.MemberLabelPillView { *; }
-keep class org.thoughtcrime.securesms.groups.ui.GroupMemberListView { *; }
-keep class org.thoughtcrime.securesms.groups.ui.PopupMenuView { *; }
-keep class org.thoughtcrime.securesms.maps.SingleAddressBottomSheet { *; }
-keep class org.thoughtcrime.securesms.mediasend.v2.MediaCountIndicatorButton { *; }
-keep class org.thoughtcrime.securesms.profiles.spoofing.ReviewBannerView { *; }
-keep class org.thoughtcrime.securesms.reactions.ReactionsConversationView { *; }
-keep class org.thoughtcrime.securesms.revealable.ViewOnceMessageView { *; }
-keep class org.thoughtcrime.securesms.scribbles.BrushWidthPreviewView { *; }
-keep class org.thoughtcrime.securesms.scribbles.ImageEditorHudV2 { *; }
-keep class org.thoughtcrime.securesms.scribbles.RotationDialView { *; }
-keep class org.thoughtcrime.securesms.stories.StoryFirstTimeNavigationView { *; }
-keep class org.thoughtcrime.securesms.stories.StoryTextPostView { *; }
-keep class org.thoughtcrime.securesms.stories.StoryVolumeBar { *; }
-keep class org.thoughtcrime.securesms.stories.viewer.reply.composer.StoryReplyComposer { *; }
-keep class org.thoughtcrime.securesms.util.views.CircularProgressMaterialButton { *; }
-keep class org.thoughtcrime.securesms.util.views.DarkOverflowToolbar { *; }
-keep class org.thoughtcrime.securesms.util.views.LearnMoreTextView { *; }
-keep class org.thoughtcrime.securesms.video.inline.InlineVideoHost { *; }

# Crashlytics. Nothing here is needed today: minifyEnabled is false, so no rule file is read.
# These are the four rules Crashlytics asks for, kept beside the others so that the day shrinking is
# switched on the crash report still names its own classes instead of a stack of a.b.c.
-keepattributes SourceFile,LineNumberTable
-keep class com.google.firebase.crashlytics.** { *; }
-keep class com.devicehealth.app.CrashReporting { *; }
-keep class com.devicehealth.app.Crash { *; }
