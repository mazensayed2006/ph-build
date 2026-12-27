package org.thoughtcrime.securesms.keyvalue

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.preference.PreferenceDataStore
import org.signal.remoteconfig.RemoteConfig
import org.signal.storage.keyvalue.ApkUpdateValues
import org.signal.storage.keyvalue.CallQualityValues
import org.signal.storage.keyvalue.CertificateValues
import org.signal.storage.keyvalue.EmojiValues
import org.signal.storage.keyvalue.ImageEditorValues
import org.signal.storage.keyvalue.KeyValueDatabase
import org.signal.storage.keyvalue.KeyValueStore
import org.signal.storage.keyvalue.LabsValues
import org.signal.storage.keyvalue.NotificationProfileValues
import org.signal.storage.keyvalue.OnboardingValues
import org.signal.storage.keyvalue.PhoneNumberPrivacyValues
import org.signal.storage.keyvalue.PinValues
import org.signal.storage.keyvalue.ProxyValues
import org.signal.storage.keyvalue.RegistrationValues
import org.signal.storage.keyvalue.ReleaseChannelValues
import org.signal.storage.keyvalue.RemoteConfigValues
import org.signal.storage.keyvalue.SignalPreferenceDataStore
import org.signal.storage.keyvalue.StorageServiceValues
import org.signal.storage.keyvalue.SvrValues
import org.signal.storage.keyvalue.TooltipValues
import org.signal.storage.keyvalue.UiHintValues
import org.thoughtcrime.securesms.lock.RegistrationLockReminders

/**
 * Simple, encrypted key-value store.
 */
class SignalStore(context: Application, private val store: KeyValueStore) {

  val accountValues = AccountValues(store, context)
  val svrValues = SvrValues(
    store = store,
    deriveMasterKey = { account.accountEntropyPool.deriveMasterKey() }
  )
  val registrationValues = RegistrationValues(store, context)
  val pinValues = PinValues(store, context, RegistrationLockReminders.INITIAL_INTERVAL)
  val remoteConfigValues = RemoteConfigValues(store)
  val storageServiceValues = StorageServiceValues(store, svrValues)
  val uiHintValues = UiHintValues(store, context)
  val tooltipValues = TooltipValues(store, context)
  val miscValues = MiscellaneousValues(store, context)
  val internalValues = InternalValues(store)
  val emojiValues = EmojiValues(store)
  val settingsValues = SettingsValues(store, context)
  val certificateValues = CertificateValues(store, context)
  val phoneNumberPrivacyValues = PhoneNumberPrivacyValues(store) { account.isPhoneNumberless }
  val onboardingValues = OnboardingValues(store)
  val wallpaperValues = WallpaperValues(store)
  val inAppPaymentValues = InAppPaymentValues(store)
  val proxyValues = ProxyValues(store)
  val rateLimitValues = RateLimitValues(store)
  val chatColorsValues = ChatColorsValues(store)
  val imageEditorValues = ImageEditorValues(store)
  val notificationProfileValues = NotificationProfileValues(store)
  val releaseChannelValues = ReleaseChannelValues(store)
  val storyValues = StoryValues(store)
  val apkUpdateValues = ApkUpdateValues(store, context)
  val backupValues = BackupValues(store, context)
  val callQualityValues = CallQualityValues(store)
  val labsValues = LabsValues(store) { RemoteConfig.internalUser }

  init {
    SignalStoreChangeListeners.register(this)
  }

  companion object {

    private var instance: SignalStore? = null

    @JvmStatic
    fun init(context: Application) {
      if (instance == null) {
        synchronized(SignalStore::class.java) {
          if (instance == null) {
            instance = SignalStore(context, KeyValueStore(KeyValueDatabase.getInstance(context)))
          }
        }
      }
    }

    @JvmStatic
    fun onFirstEverAppLaunch() {
      account.onFirstEverAppLaunch()
      svr.onFirstEverAppLaunch()
      registration.onFirstEverAppLaunch()
      pin.onFirstEverAppLaunch()
      remoteConfig.onFirstEverAppLaunch()
      storageService.onFirstEverAppLaunch()
      uiHints.onFirstEverAppLaunch()
      tooltips.onFirstEverAppLaunch()
      misc.onFirstEverAppLaunch()
      internal.onFirstEverAppLaunch()
      emoji.onFirstEverAppLaunch()
      settings.onFirstEverAppLaunch()
      certificate.onFirstEverAppLaunch()
      phoneNumberPrivacy.onFirstEverAppLaunch()
      onboarding.onFirstEverAppLaunch()
      wallpaper.onFirstEverAppLaunch()
      inAppPayments.onFirstEverAppLaunch()
      proxy.onFirstEverAppLaunch()
      rateLimit.onFirstEverAppLaunch()
      chatColors.onFirstEverAppLaunch()
      imageEditor.onFirstEverAppLaunch()
      notificationProfile.onFirstEverAppLaunch()
      releaseChannel.onFirstEverAppLaunch()
      story.onFirstEverAppLaunch()
      apkUpdate.onFirstEverAppLaunch()
      backup.onFirstEverAppLaunch()
      callQuality.onFirstEverAppLaunch()
      labs.onFirstEverAppLaunch()
    }

    @JvmStatic
    val keysToIncludeInBackup: List<String>
      get() {
        return account.keysToIncludeInBackup +
          svr.keysToIncludeInBackup +
          registration.keysToIncludeInBackup +
          pin.keysToIncludeInBackup +
          remoteConfig.keysToIncludeInBackup +
          storageService.keysToIncludeInBackup +
          uiHints.keysToIncludeInBackup +
          tooltips.keysToIncludeInBackup +
          misc.keysToIncludeInBackup +
          internal.keysToIncludeInBackup +
          emoji.keysToIncludeInBackup +
          settings.keysToIncludeInBackup +
          certificate.keysToIncludeInBackup +
          phoneNumberPrivacy.keysToIncludeInBackup +
          onboarding.keysToIncludeInBackup +
          wallpaper.keysToIncludeInBackup +
          inAppPayments.keysToIncludeInBackup +
          proxy.keysToIncludeInBackup +
          rateLimit.keysToIncludeInBackup +
          chatColors.keysToIncludeInBackup +
          imageEditor.keysToIncludeInBackup +
          notificationProfile.keysToIncludeInBackup +
          releaseChannel.keysToIncludeInBackup +
          story.keysToIncludeInBackup +
          apkUpdate.keysToIncludeInBackup +
          backup.keysToIncludeInBackup +
          callQuality.keysToIncludeInBackup +
          labs.keysToIncludeInBackup
      }

    /**
     * OURS. The store, or a clear answer about why it is not there yet.
     *
     * Every accessor here used to be `instance!!`. `instance` is set by [init], which this app runs
     * from StoreInit on a background thread so the first page opens at once - so anything that
     * touched the store before that thread finished got
     *
     *   java.lang.NullPointerException ... SignalStore$Companion.getInternal(SignalStore.kt:216)
     *
     * and, when it happened inside a static initializer, the JVM never retried the class and the
     * whole process lost the store. That was 32 screens and 60 layouts in the harness, and the same
     * race on a phone.
     *
     * So a caller waits for the store instead of being handed a null:
     *
     *  - a background thread waits up to [BACKGROUND_WAIT_MS], which covers a slow first launch;
     *  - the main thread waits up to [MAIN_THREAD_GRACE_MS] and then gives up rather than freeze -
     *    a screen that needs encrypted settings in the first seconds of a cold start gets an error
     *    that names the state, not a frozen UI;
     *  - the store's own opening thread never waits: it is the one doing the work.
     *
     * When the wait runs out the exception says what the store is doing, so the screen can show it.
     */
    private const val MAIN_THREAD_GRACE_MS = 2000L
    private const val BACKGROUND_WAIT_MS = 5000L

    private fun requireStore(): SignalStore {
      instance?.let { return it }

      if (com.devicehealth.app.StoreInit.onStoreThread()) {
        throw IllegalStateException("The store is being opened on this thread and cannot be read yet.")
      }

      val mainThread = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
      com.devicehealth.app.StoreInit.await(if (mainThread) MAIN_THREAD_GRACE_MS else BACKGROUND_WAIT_MS)

      return instance ?: throw IllegalStateException(
        "The store is not open yet (" + com.devicehealth.app.StoreInit.stateDescription() + "). " +
          "It holds the encrypted settings, so it cannot answer before the database is open."
      )
    }

    /**
     * Forces the store to re-fetch all of it's data from the database.
     * Should only be used for testing!
     */
    @VisibleForTesting
    fun resetCache() {
      requireStore().store.resetCache()
    }

    /**
     * Swaps out the singleton for a test instance. Pass null to clear it. Should only be used for testing!
     */
    @VisibleForTesting
    fun testInject(instance: SignalStore?) {
      Companion.instance = instance
    }

    /**
     * Restoring a backup changes the underlying disk values, so the cache needs to be reset.
     */
    @JvmStatic
    fun onPostBackupRestore() {
      requireStore().store.resetCache()
      requireStore().settingsValues.restoreLegacySharedPrefsAfterBackupRestore()
    }

    @JvmStatic
    val account: AccountValues
      get() = requireStore().accountValues

    @JvmStatic
    val svr: SvrValues
      get() = requireStore().svrValues

    @JvmStatic
    val registration: RegistrationValues
      get() = requireStore().registrationValues

    @JvmStatic
    val pin: PinValues
      get() = requireStore().pinValues

    @JvmStatic
    @get:JvmName("remoteConfig")
    val remoteConfig: RemoteConfigValues
      get() = requireStore().remoteConfigValues

    @JvmStatic
    val storageService: StorageServiceValues
      get() = requireStore().storageServiceValues

    @JvmStatic
    val uiHints: UiHintValues
      get() = requireStore().uiHintValues

    @JvmStatic
    val tooltips: TooltipValues
      get() = requireStore().tooltipValues

    @JvmStatic
    val misc: MiscellaneousValues
      get() = requireStore().miscValues

    @JvmStatic
    val internal: InternalValues
      get() = requireStore().internalValues

    @JvmStatic
    val emoji: EmojiValues
      get() = requireStore().emojiValues

    @JvmStatic
    val settings: SettingsValues
      get() = requireStore().settingsValues

    @JvmStatic
    val certificate: CertificateValues
      get() = requireStore().certificateValues

    @JvmStatic
    val phoneNumberPrivacy: PhoneNumberPrivacyValues
      get() = requireStore().phoneNumberPrivacyValues

    @JvmStatic
    val onboarding: OnboardingValues
      get() = requireStore().onboardingValues

    @JvmStatic
    val wallpaper: WallpaperValues
      get() = requireStore().wallpaperValues

    @JvmStatic
    @get:JvmName("inAppPayments")
    val inAppPayments: InAppPaymentValues
      get() = requireStore().inAppPaymentValues

    @JvmStatic
    val proxy: ProxyValues
      get() = requireStore().proxyValues

    @JvmStatic
    val rateLimit: RateLimitValues
      get() = requireStore().rateLimitValues

    @JvmStatic
    @get:JvmName("chatColors")
    val chatColors: ChatColorsValues
      get() = requireStore().chatColorsValues

    val imageEditor: ImageEditorValues
      get() = requireStore().imageEditorValues

    @JvmStatic
    @get:JvmName("notificationProfile")
    val notificationProfile: NotificationProfileValues
      get() = requireStore().notificationProfileValues

    @JvmStatic
    val releaseChannel: ReleaseChannelValues
      get() = requireStore().releaseChannelValues

    @JvmStatic
    val story: StoryValues
      get() = requireStore().storyValues

    @JvmStatic
    @get:JvmName("apkUpdate")
    val apkUpdate: ApkUpdateValues
      get() = requireStore().apkUpdateValues

    @JvmStatic
    val backup: BackupValues
      get() = requireStore().backupValues

    @JvmStatic
    @get:JvmName("callQuality")
    val callQuality: CallQualityValues
      get() = requireStore().callQualityValues

    @JvmStatic
    val labs: LabsValues
      get() = requireStore().labsValues

    val groupsV2AciAuthorizationCache: GroupsV2AuthorizationSignalStoreCache
      get() = GroupsV2AuthorizationSignalStoreCache.createAciCache(requireStore().store)

    /* Their modules call these as functions; in this tree they are properties. These forwards
       keep both shapes working so the ported call sites read exactly as theirs do. */
    @JvmStatic
    fun account(): AccountValues = account
    @JvmStatic
    fun backup(): BackupValues = backup
    @JvmStatic
    fun certificate(): CertificateValues = certificate
    @JvmStatic
    fun emoji(): EmojiValues = emoji
    @JvmStatic
    fun internal(): InternalValues = internal
    @JvmStatic
    fun labs(): LabsValues = labs
    @JvmStatic
    fun misc(): MiscellaneousValues = misc
    @JvmStatic
    fun onboarding(): OnboardingValues = onboarding
    @JvmStatic
    fun phoneNumberPrivacy(): PhoneNumberPrivacyValues = phoneNumberPrivacy
    @JvmStatic
    fun payments(): PaymentsValues = PaymentsValues()

    @JvmStatic
    fun pin(): PinValues = pin
    @JvmStatic
    fun proxy(): ProxyValues = proxy
    @JvmStatic
    fun rateLimit(): RateLimitValues = rateLimit
    @JvmStatic
    fun registration(): RegistrationValues = registration
    @JvmStatic
    fun releaseChannel(): ReleaseChannelValues = releaseChannel
    @JvmStatic
    fun settings(): SettingsValues = settings
    @JvmStatic
    fun storageService(): StorageServiceValues = storageService
    @JvmStatic
    fun story(): StoryValues = story
    @JvmStatic
    fun svr(): SvrValues = svr
    @JvmStatic
    fun tooltips(): TooltipValues = tooltips
    @JvmStatic
    fun uiHints(): UiHintValues = uiHints
    @JvmStatic
    fun wallpaper(): WallpaperValues = wallpaper

    fun getPreferenceDataStore(): PreferenceDataStore {
      return SignalPreferenceDataStore(requireStore().store)
    }

    /**
     * Ensures any pending writes are finished. Only intended to be called by
     * [SignalUncaughtExceptionHandler].
     */
    @JvmStatic
    fun blockUntilAllWritesFinished() {
      requireStore().store.blockUntilAllWritesFinished()
    }
  }
}
