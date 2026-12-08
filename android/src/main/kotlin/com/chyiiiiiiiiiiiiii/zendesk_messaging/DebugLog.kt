package com.chyiiiiiiiiiiiiii.zendesk_messaging

import android.util.Log

// Set from the host app's debuggable flag, so release builds log nothing.
internal var debugLoggingEnabled = false

internal fun debugLog(message: Any?) {
    if (debugLoggingEnabled) Log.d("ZendeskMessaging", message.toString())
}
