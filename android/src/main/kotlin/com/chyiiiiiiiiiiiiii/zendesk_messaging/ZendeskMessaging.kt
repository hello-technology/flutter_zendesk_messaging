package com.chyiiiiiiiiiiiiii.zendesk_messaging

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import io.flutter.plugin.common.MethodChannel
import zendesk.android.Zendesk
import zendesk.android.ZendeskUser
import zendesk.android.events.ZendeskEvent
import zendesk.android.events.ZendeskEventListener
import zendesk.android.events.exception.ZendeskJwtExpiredException
import zendesk.android.messaging.Messaging
import zendesk.android.messaging.MessagingDelegate
import zendesk.android.messaging.MessagingScreen
import zendesk.android.messaging.UrlSource
import zendesk.messaging.android.DefaultMessagingFactory
import zendesk.messaging.android.push.PushNotifications
import zendesk.messaging.android.push.PushResponsibility

class ZendeskMessaging(
    private val plugin: ZendeskMessagingPlugin,
    private val channel: MethodChannel
) {
    companion object {
        const val TAG = "[ZendeskMessaging]"

        // Method channel event keys
        const val EVENT_UNREAD_MESSAGES = "unread_messages"
        const val EVENT_ZENDESK_EVENT = "zendesk_event"
        const val EVENT_LINK_TAPPED = "link_tapped"

        private const val COMPOSER_HIDE_MAX_RETRIES = 20
        private const val COMPOSER_HIDE_RETRY_DELAY_MS = 150L
    }

    // The SDK has no close call, and its chat is singleTask in a task of its own, so
    // bringing the app's Activity to the front would leave it behind for Back to find.
    private val sdkActivities = mutableSetOf<Activity>()
    val sdkActivityTracker = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity.javaClass.name.startsWith("zendesk.")) sdkActivities.add(activity)
        }

        override fun onActivityDestroyed(activity: Activity) {
            sdkActivities.remove(activity)
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    }

    // Kept here because the delegate must answer synchronously, which rules out asking Dart.
    private var handledLinkHosts: Set<String> = emptySet()
    private val mainHandler = Handler(Looper.getMainLooper())

    // Must be this zendesk.android.messaging class: the SDK never calls the
    // overload that zendesk.messaging.android.MessagingDelegate adds.
    private val linkDelegate = object : MessagingDelegate() {
        override fun shouldHandleUrl(url: String, urlSource: UrlSource): Boolean {
            if (Uri.parse(url).host?.lowercase() !in handledLinkHosts) return true
            mainHandler.post {
                channel.invokeMethod(EVENT_LINK_TAPPED, mapOf("url" to url))
            }
            return false
        }
    }

    // Event listener for all Zendesk events
    private var eventListenerRegistered = false
    private var lastConnectionStatus = "unknown"

    private val zendeskEventListener = ZendeskEventListener { zendeskEvent ->
        handleZendeskEvent(zendeskEvent)
    }

    private fun handleZendeskEvent(zendeskEvent: ZendeskEvent) {
        val payload: Map<String, Any?> = when (zendeskEvent) {
            is ZendeskEvent.UnreadMessageCountChanged -> {
                val totalUnreadCount = zendeskEvent.data.totalUnreadMessagesCount
                // Legacy callback for backwards compatibility
                channel.invokeMethod(EVENT_UNREAD_MESSAGES, mapOf("messages_count" to totalUnreadCount))
                mapOf(
                    "type" to "unreadMessageCountChanged",
                    "timestamp" to zendeskEvent.timestamp,
                    "totalUnreadCount" to totalUnreadCount,
                    "conversationId" to zendeskEvent.data.conversationId,
                    "conversationUnreadCount" to zendeskEvent.data.unreadCountInConversation,
                )
            }

            is ZendeskEvent.AuthenticationFailed -> mapOf(
                "type" to "authenticationFailed",
                "timestamp" to System.currentTimeMillis(),
                "errorCode" to "authentication_failed",
                "errorMessage" to (zendeskEvent.error.message ?: "Unknown error"),
                "isJwtExpired" to (zendeskEvent.error is ZendeskJwtExpiredException),
            )

            is ZendeskEvent.FieldValidationFailed -> mapOf(
                "type" to "fieldValidationFailed",
                "timestamp" to System.currentTimeMillis(),
                "errors" to zendeskEvent.errors.map { it.toString() },
            )

            is ZendeskEvent.ConnectionStatusChanged -> {
                // CONNECTED_REALTIME -> "connectedrealtime", the form Dart parses
                lastConnectionStatus = zendeskEvent.connectionStatus.name.lowercase().replace("_", "")
                mapOf(
                    "type" to "connectionStatusChanged",
                    "timestamp" to System.currentTimeMillis(),
                    "status" to lastConnectionStatus,
                )
            }

            is ZendeskEvent.SendMessageFailed -> mapOf(
                "type" to "sendMessageFailed",
                "timestamp" to System.currentTimeMillis(),
                "errorMessage" to (zendeskEvent.cause.message ?: "Unknown error"),
            )

            is ZendeskEvent.ConversationAdded -> mapOf(
                "type" to "conversationAdded",
                "timestamp" to System.currentTimeMillis(),
                "conversationId" to zendeskEvent.conversationId,
            )

            is ZendeskEvent.ConversationStarted -> mapOf(
                "type" to "conversationStarted",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.conversationId,
            )

            is ZendeskEvent.ConversationOpened -> mapOf(
                "type" to "conversationOpened",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.conversationId,
            )

            is ZendeskEvent.MessagesShown -> mapOf(
                "type" to "messagesShown",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.conversationId,
                "messages" to zendeskEvent.messages.map { message ->
                    mapOf("id" to message.id, "conversationId" to zendeskEvent.conversationId)
                },
            )

            is ZendeskEvent.ProactiveMessageDisplayed -> mapOf(
                "type" to "proactiveMessageDisplayed",
                "timestamp" to zendeskEvent.timestamp,
                "proactiveMessageId" to zendeskEvent.data.proactiveMessageId.toString(),
                "campaignId" to zendeskEvent.data.campaignId,
            )

            is ZendeskEvent.ProactiveMessageClicked -> mapOf(
                "type" to "proactiveMessageClicked",
                "timestamp" to zendeskEvent.timestamp,
                "proactiveMessageId" to zendeskEvent.data.proactiveMessageId.toString(),
                "campaignId" to zendeskEvent.data.campaignId,
            )

            is ZendeskEvent.ConversationWithAgentRequested -> mapOf(
                "type" to "conversationWithAgentRequested",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
            )

            is ZendeskEvent.ConversationAgentAssigned -> mapOf(
                "type" to "conversationWithAgentAssigned",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
            )

            is ZendeskEvent.ConversationServedByAgent -> mapOf(
                "type" to "conversationServedByAgent",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
                "agentId" to zendeskEvent.data.agentId,
            )

            is ZendeskEvent.MessagingOpened -> mapOf(
                "type" to "messagingOpened",
                "timestamp" to zendeskEvent.timestamp,
            )

            is ZendeskEvent.MessagingClosed -> mapOf(
                "type" to "messagingClosed",
                "timestamp" to zendeskEvent.timestamp,
            )

            is ZendeskEvent.NewConversationButtonClicked -> mapOf(
                "type" to "newConversationButtonClicked",
                "timestamp" to zendeskEvent.timestamp,
            )

            is ZendeskEvent.PostbackButtonClicked -> mapOf(
                "type" to "postbackButtonClicked",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
                "actionName" to zendeskEvent.data.actionName,
            )

            is ZendeskEvent.ConversationExtensionOpened -> mapOf(
                "type" to "conversationExtensionOpened",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
                "extensionUrl" to zendeskEvent.data.url,
            )

            is ZendeskEvent.ConversationExtensionDisplayed -> mapOf(
                "type" to "conversationExtensionDisplayed",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
                "extensionUrl" to zendeskEvent.data.url,
            )

            is ZendeskEvent.ArticleBrowserClicked -> mapOf(
                "type" to "articleBrowserClicked",
                "timestamp" to zendeskEvent.timestamp,
                "articleUrl" to zendeskEvent.data.url,
            )

            // The SDK reports an article id and title here, not a URL.
            is ZendeskEvent.ArticleClicked -> mapOf(
                "type" to "articleClicked",
                "timestamp" to zendeskEvent.timestamp,
            )

            is ZendeskEvent.NotificationDisplayed -> mapOf(
                "type" to "notificationDisplayed",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
            )

            is ZendeskEvent.NotificationOpened -> mapOf(
                "type" to "notificationOpened",
                "timestamp" to zendeskEvent.timestamp,
                "conversationId" to zendeskEvent.data.conversationId,
            )

            else -> {
                // Forward compatibility with new SDK event types
                debugLog("$TAG - Unknown event type: $zendeskEvent")
                return
            }
        }
        channel.invokeMethod(EVENT_ZENDESK_EVENT, payload)
    }

    fun initialize(channelKey: String, result: MethodChannel.Result) {
        // Zendesk.initialize takes a Context; the application context also works with no Activity attached.
        val context = plugin.applicationContext ?: plugin.activity ?: run {
            result.error("no_context", "Zendesk.initialize needs a Context", null)
            return
        }
        Zendesk.initialize(
            context,
            channelKey,
            successCallback = { value ->
                plugin.isInitialized = true
                applyLinkDelegate()
                debugLog("$TAG - initialize success - $value")
                result.success(null)
            },
            failureCallback = { error ->
                plugin.isInitialized = false
                debugLog("$TAG - initialize failure - $error")
                result.error("initialize_error", error.message, null)
            },
            messagingFactory = DefaultMessagingFactory()
        )
    }

    fun invalidate() {
        removeEventListener()
        Zendesk.invalidate()
        lastConnectionStatus = "unknown"
        plugin.isInitialized = false
        plugin.isLoggedIn = false
        debugLog("$TAG - invalidated")
    }

    fun show(exitAction: String?) {
        val activity = plugin.activity ?: return
        Zendesk.instance.messaging.showMessaging(
            activity,
            MessagingScreen.MostRecentActiveConversation(onExit = resolveExitAction(exitAction))
        )
        debugLog("$TAG - show")
    }

    fun showConversation(conversationId: String, exitAction: String?, isClosed: Boolean) {
        val activity = plugin.activity ?: return
        Zendesk.instance.messaging.showMessaging(
            activity,
            MessagingScreen.Conversation(id = conversationId, onExit = resolveExitAction(exitAction))
        )
        if (isClosed) {
            scheduleComposerHide(activity.application)
        }
        debugLog("$TAG - showConversation: $conversationId (isClosed: $isClosed)")
    }

    fun showConversationList() {
        val activity = plugin.activity ?: return
        Zendesk.instance.messaging.showMessaging(
            activity,
            MessagingScreen.ConversationsList
        )
        debugLog("$TAG - showConversationList")
    }

    fun startNewConversation(exitAction: String?) {
        val activity = plugin.activity ?: return
        Zendesk.instance.messaging.showMessaging(
            activity,
            MessagingScreen.NewConversation(onExit = resolveExitAction(exitAction))
        )
        debugLog("$TAG - startNewConversation")
    }

    private fun resolveExitAction(exitAction: String?): MessagingScreen.ExitAction =
        if (exitAction == "return_to_conversation_list") {
            MessagingScreen.ExitAction.ReturnToConversationList
        } else {
            MessagingScreen.ExitAction.Close
        }

    // Hides the composer so a closed conversation stays read-only.

    /**
     * Registers a one-shot [Application.ActivityLifecycleCallbacks] that fires
     * when the next Zendesk Activity is resumed.  At that point the window is
     * guaranteed to exist, so we start a retry loop that keeps trying to find
     * and hide the composer until it succeeds or retries are exhausted.
     */
    private fun scheduleComposerHide(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                // Unregister immediately — one-shot only.
                app.unregisterActivityLifecycleCallbacks(this)
                retryHideComposer(a, COMPOSER_HIDE_MAX_RETRIES)
            }

            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    /**
     * Tries to hide the composer in [activity].  If the view tree is not yet
     * ready (EditText not found), schedules another attempt after
     * [COMPOSER_HIDE_RETRY_DELAY_MS] ms, up to [attemptsLeft] more times.
     */
    private fun retryHideComposer(activity: Activity, attemptsLeft: Int) {
        if (attemptsLeft <= 0) {
            debugLog("retryHideComposer — gave up after all attempts")
            return
        }
        val decorView = activity.window?.decorView ?: return
        decorView.post {
            val hidden = tryHideComposer(activity)
            if (!hidden) {
                Handler(Looper.getMainLooper()).postDelayed({
                    retryHideComposer(activity, attemptsLeft - 1)
                }, COMPOSER_HIDE_RETRY_DELAY_MS)
            }
        }
    }

    /**
     * Attempts a single hide pass.  Returns `true` if the composer was found
     * and hidden, `false` if not found yet.
     */
    private fun tryHideComposer(activity: Activity): Boolean {
        return try {
            val contentRoot = activity.window?.decorView
                ?.findViewById<ViewGroup>(android.R.id.content) ?: return false

            val editText = findFirstEditText(contentRoot) ?: return false

            // Walk up to a direct child of contentRoot so we hide the full
            // composer bar, not just the EditText itself.
            var candidate: View = editText
            while (candidate.parent != null && candidate.parent !== contentRoot) {
                candidate = candidate.parent as? View ?: break
            }

            // Only hide if the candidate sits in the bottom half of the screen
            // (guards against accidentally hiding a message input in the middle).
            val location = IntArray(2)
            candidate.getLocationInWindow(location)
            val screenMidY = contentRoot.height / 2

            if (screenMidY > 0 && location[1] > screenMidY) {
                candidate.visibility = View.GONE
            } else {
                // Fallback: hide the EditText's immediate parent container.
                (editText.parent as? View)?.visibility = View.GONE
            }

            debugLog("tryHideComposer — composer hidden successfully")
            true
        } catch (e: Exception) {
            debugLog("tryHideComposer — error: ${e.message}")
            false
        }
    }

    private fun findFirstEditText(view: View): EditText? {
        if (view is EditText) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findFirstEditText(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    fun getUnreadMessageCount(): Int =
        try {
            Zendesk.instance.messaging.getUnreadMessageCount()
        } catch (error: Throwable) {
            debugLog("$TAG - getUnreadMessageCount error: ${error.message}")
            0
        }

    fun getUnreadMessageCountForConversation(conversationId: String): Int =
        try {
            Zendesk.instance.messaging.getUnreadMessageCount(conversationId)
        } catch (error: Throwable) {
            debugLog("$TAG - getUnreadMessageCountForConversation error: ${error.message}")
            0
        }

    fun setConversationTags(tags: List<String>) {
        Zendesk.instance.messaging.setConversationTags(tags)
        debugLog("$TAG - setConversationTags: $tags")
    }

    fun clearConversationTags() {
        Zendesk.instance.messaging.clearConversationTags()
        debugLog("$TAG - clearConversationTags")
    }

    fun loginUser(jwt: String, result: MethodChannel.Result) {
        Zendesk.instance.loginUser(
            jwt,
            { user ->
                plugin.isLoggedIn = true
                result.success(
                    mapOf(
                        "id" to user.id,
                        "externalId" to user.externalId,
                        "authenticationType" to getAuthenticationType(user)
                    )
                )
                debugLog("$TAG - loginUser success")
            },
            { error ->
                debugLog("$TAG - Login failure : ${error.message}")
                result.error("login_error", error.message, null)
            }
        )
    }

    fun logoutUser(result: MethodChannel.Result) {
        Zendesk.instance.logoutUser(
            successCallback = {
                plugin.isLoggedIn = false
                result.success(null)
                debugLog("$TAG - logoutUser success")
            },
            failureCallback = { error ->
                debugLog("$TAG - Logout failure : ${error.message}")
                result.error("logout_error", error.message, null)
            }
        )
    }

    fun getCurrentUser(result: MethodChannel.Result) {
        try {
            Zendesk.instance.getCurrentUser { user ->
                if (user != null) {
                    result.success(
                        mapOf(
                            "id" to user.id,
                            "externalId" to user.externalId,
                            "authenticationType" to getAuthenticationType(user)
                        )
                    )
                } else {
                    result.success(null)
                }
            }
        } catch (error: Throwable) {
            debugLog("$TAG - getCurrentUser error: ${error.message}")
            result.success(null)
        }
    }

    private fun getAuthenticationType(user: ZendeskUser): String {
        return try {
            when (user.authenticationType) {
                zendesk.android.ZendeskAuthenticationType.Jwt -> "jwt"
                else -> "anonymous"
            }
        } catch (e: Throwable) {
            "anonymous"
        }
    }

    fun getConnectionStatus(): String = lastConnectionStatus

    fun listenMessageCountChanged() {
        if (eventListenerRegistered) return
        Zendesk.instance.addEventListener(zendeskEventListener)
        eventListenerRegistered = true
        debugLog("$TAG - listenMessageCountChanged - Event listener added")
    }

    private fun removeEventListener() {
        if (!eventListenerRegistered) return
        Zendesk.instance.removeEventListener(zendeskEventListener)
        eventListenerRegistered = false
    }

    fun setConversationFields(fields: Map<String, String>) {
        Zendesk.instance.messaging.setConversationFields(fields)
        debugLog("$TAG - setConversationFields: $fields")
    }

    fun clearConversationFields() {
        Zendesk.instance.messaging.clearConversationFields()
        debugLog("$TAG - clearConversationFields")
    }

    // ============================================================================
    // Locale
    // ============================================================================

    fun closeMessaging() {
        sdkActivities.toList().forEach { it.finish() }
        debugLog("$TAG - closeMessaging")
    }

    fun setHandledLinkHosts(hosts: List<String>) {
        handledLinkHosts = hosts.toSet()
        applyLinkDelegate()
    }

    // With no hosts the delegate is left alone, so an app that set its own keeps it.
    private fun applyLinkDelegate() {
        if (handledLinkHosts.isNotEmpty()) {
            Messaging.setDelegate(linkDelegate)
        }
    }

    fun setLocale(locale: String) {
        val parsedLocale = java.util.Locale.forLanguageTag(locale)
        java.util.Locale.setDefault(parsedLocale)

        // Update application context so new Activities launched by the SDK
        // inherit the correct locale for resource resolution
        plugin.activity?.applicationContext?.let { appContext ->
            val appConfig = android.content.res.Configuration(appContext.resources.configuration)
            appConfig.setLocale(parsedLocale)
            @Suppress("DEPRECATION")
            appContext.resources.updateConfiguration(appConfig, appContext.resources.displayMetrics)
        }

        // Update current activity context for immediate effect
        plugin.activity?.let { activity ->
            val config = android.content.res.Configuration(activity.resources.configuration)
            config.setLocale(parsedLocale)
            @Suppress("DEPRECATION")
            activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
        }
        debugLog("$TAG - setLocale: $locale")
    }

    // ============================================================================
    // Push Notifications
    // ============================================================================

    /**
     * Update the push notification token with Zendesk.
     * Call this when receiving a new FCM token.
     */
    fun updatePushNotificationToken(token: String) {
        try {
            PushNotifications.updatePushNotificationToken(token)
            debugLog("$TAG - updatePushNotificationToken: token updated")
        } catch (error: Throwable) {
            debugLog("$TAG - updatePushNotificationToken error: ${error.message}")
            throw error
        }
    }

    /**
     * Check if a push notification should be displayed by Zendesk.
     * Returns the responsibility indicating how to handle the notification.
     */
    fun shouldBeDisplayed(messageData: Map<String, String>): String {
        return try {
            val responsibility = PushNotifications.shouldBeDisplayed(messageData)
            val result = when (responsibility) {
                PushResponsibility.MESSAGING_SHOULD_DISPLAY -> "messaging_should_display"
                PushResponsibility.MESSAGING_SHOULD_NOT_DISPLAY -> "messaging_should_not_display"
                PushResponsibility.NOT_FROM_MESSAGING -> "not_from_messaging"
                else -> "unknown"
            }
            debugLog("$TAG - shouldBeDisplayed: $result")
            result
        } catch (error: Throwable) {
            debugLog("$TAG - shouldBeDisplayed error: ${error.message}")
            "unknown"
        }
    }

    /**
     * Handle and display a push notification.
     * Returns true if the notification was handled by Zendesk.
     */
    fun handleNotification(context: Context, messageData: Map<String, String>): Boolean {
        return try {
            val responsibility = PushNotifications.shouldBeDisplayed(messageData)
            if (responsibility == PushResponsibility.MESSAGING_SHOULD_DISPLAY) {
                PushNotifications.displayNotification(context, messageData)
                debugLog("$TAG - handleNotification: notification displayed")
                true
            } else {
                debugLog("$TAG - handleNotification: not a Zendesk notification")
                false
            }
        } catch (error: Throwable) {
            debugLog("$TAG - handleNotification error: ${error.message}")
            false
        }
    }

    /**
     * Handle a notification tap event.
     * Opens the messaging UI to the relevant conversation.
     */
    fun handleNotificationTap(context: Context, messageData: Map<String, String>) {
        try {
            val responsibility = PushNotifications.shouldBeDisplayed(messageData)
            if (responsibility == PushResponsibility.MESSAGING_SHOULD_DISPLAY) {
                // Show messaging UI - the SDK will navigate to the correct conversation
                Zendesk.instance.messaging.showMessaging(
                    plugin.activity!!,
                    MessagingScreen.MostRecentActiveConversation()
                )
                debugLog("$TAG - handleNotificationTap: opened messaging")
            } else {
                debugLog("$TAG - handleNotificationTap: not a Zendesk notification")
            }
        } catch (error: Throwable) {
            debugLog("$TAG - handleNotificationTap error: ${error.message}")
            throw error
        }
    }
}
