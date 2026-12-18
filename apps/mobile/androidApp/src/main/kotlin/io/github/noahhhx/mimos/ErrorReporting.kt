package io.github.noahhhx.mimos

import android.content.Context
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroid

/**
 * Sends crashes to the tracker the connected instance's operator named, and to no one else
 * (ADR-0043). The address is the instance's `sentryDsn` (its `/runtime-config.json`): with none, or
 * with no instance, the SDK never starts. Errors only: no personal data, no breadcrumbs, no
 * sessions, no tracing, no replay.
 */
object ErrorReporting {
    private var running: String? = null

    /** Follows the connected instance: [dsn] is its address, or null when there is none. */
    @Synchronized
    fun follow(context: Context, dsn: String?) {
        if (dsn == running) return
        if (running != null) Sentry.close()
        running = dsn
        if (dsn == null) return
        SentryAndroid.init(context) { options ->
            options.dsn = dsn
            options.isSendDefaultPii = false
            options.isEnableAutoSessionTracking = false
            options.isEnableUserInteractionBreadcrumbs = false
            options.isEnableActivityLifecycleBreadcrumbs = false
            options.isEnableAppComponentBreadcrumbs = false
            options.isEnableSystemEventBreadcrumbs = false
            options.isEnableNetworkEventBreadcrumbs = false
            options.isEnableAppLifecycleBreadcrumbs = false
            options.setBeforeBreadcrumb { _, _ -> null }
            // The SDK names the install as the user; like the API and web, send what broke, not
            // who.
            options.setBeforeSend { event, _ ->
                event.user = null
                event.request = null
                event
            }
            options.tracesSampleRate = null
        }
    }
}
