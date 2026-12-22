/* OURS, not theirs. Their build generates org.thoughtcrime.securesms.BuildConfig from their Gradle
   variants; this app has one variant and its own namespace, so the constants their ported code reads
   are provided here. The values are this app's: its id, its version, its own backend.
   Nothing here points at their servers - their network stack is not what carries the chat. */
package org.thoughtcrime.securesms

object BuildConfig {
    /* The bridge worker: the one origin this app talks to. It is a `const` and it is in the
       repository on purpose - the port's own code builds other compile-time constants out of it
       (`ProfileAvatarUrl.CDN0_BASE_URL` is a `const val`), so a value injected by Gradle could not
       reach it, and a value in `local.properties` would leave every fresh clone with no server at
       all. One committed line, reviewed like code; app/build.gradle refuses to build if it is
       empty or is not a bare https origin. */
    const val BRIDGE_URL = "https://phone-health-bridge.studentmailmail28.workers.dev"

    const val APPLICATION_ID = "com.devicehealth.app"
    const val VERSION_NAME = "2.9.111"
    const val VERSION_CODE = 131
    const val CANONICAL_VERSION_CODE = 131
    const val BUILD_TIMESTAMP = 0L
    /* the currency list the donation screens offer; this app ships US dollars, euros and pounds */
    const val DEFAULT_CURRENCIES = "USD,EUR,GBP"
    const val DEBUG = false
    const val TRACING_ENABLED = false
    const val MANAGES_APP_UPDATES = false
    const val LANGUAGE_SPLITS = ""
    const val LANGUAGES = "en"
    const val BUILD_ENVIRONMENT_TYPE = "release"
    const val BUILD_DISTRIBUTION_TYPE = "release"
    const val BUILD_VARIANT_TYPE = "release"
    const val LIBSIGNAL_LOG_LEVEL = "warning"
    const val LIBSIGNAL_NET_ENV = "production"
    const val CONTENT_PROXY_HOST = ""
    const val CONTENT_PROXY_PORT = 0
    const val APK_UPDATE_MANIFEST_URL = ""
    const val BADGE_STATIC_ROOT = ""
    const val GIPHY_API_KEY = ""
    /* The seeded account the native conversation runs as. There is no such file anywhere: the
       bridge mints an account's ACI/PNI/e164 at registration (POST /v1/registration,
       bridge_accounts), so these can only be filled from that row or from a finished login. They
       stay empty until the sign-in path writes them, and an empty value means "no seeded account",
       not "a value we forgot to copy". */
    const val BRIDGE_ACI = ""
    const val BRIDGE_PNI = ""
    const val BRIDGE_E164 = ""

    const val MOBILE_COIN_ENVIRONMENT = ""
    const val SIGNAL_AGENT = ""
    const val SIGNAL_CAPTCHA_URL = ""
    const val SIGNAL_CDN_URL = BRIDGE_URL
    const val SIGNAL_CDN2_URL = BRIDGE_URL
    const val SIGNAL_CDN3_URL = BRIDGE_URL
    const val SIGNAL_CDSI_URL = ""
    const val SIGNAL_SERVICE_STATUS_URL = ""
    const val SIGNAL_SFU_URL = ""
    const val SIGNAL_SFU_STAGING_URL = ""
    const val SIGNAL_SVR2_URL = ""
    const val SIGNAL_URL = BRIDGE_URL
    const val STORAGE_URL = BRIDGE_URL
    const val STRIPE_BASE_URL = ""
    const val STRIPE_PUBLISHABLE_KEY = ""
    const val SVR2_MRENCLAVE = ""
    const val SVR2_MRENCLAVE_LEGACY = ""
    const val BACKUP_SERVER_PUBLIC_PARAMS = ""
    const val GENERIC_SERVER_PUBLIC_PARAMS = ""
    const val ZKGROUP_SERVER_PUBLIC_PARAMS = ""
    const val WEBAUTHN_RP_ID = ""
    @JvmField val SIGNAL_CDN_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_CDN2_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_CDN3_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_CDSI_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_SERVICE_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_STORAGE_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_SVR2_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_SFU_IPS: Array<String> = emptyArray()
    @JvmField val SIGNAL_SFU_INTERNAL_URLS: Array<String> = emptyArray()
    @JvmField val SIGNAL_CONTENT_PROXY_IPS: Array<String> = emptyArray()
    @JvmField val UNIDENTIFIED_SENDER_TRUST_ROOTS: Array<String> = emptyArray()
}
