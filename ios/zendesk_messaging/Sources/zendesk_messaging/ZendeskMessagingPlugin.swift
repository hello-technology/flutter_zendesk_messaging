import Flutter
import UIKit

@objc(ZendeskMessagingPlugin)
public class ZendeskMessagingPlugin: NSObject, FlutterPlugin {
    let TAG = "[ZendeskMessagingPlugin]"
    private var channel: FlutterMethodChannel
    private var zendeskMessaging: ZendeskMessaging?
    var isInitialized = false
    var isLoggedIn = false

    init(channel: FlutterMethodChannel) {
        self.channel = channel
        super.init()
        self.zendeskMessaging = ZendeskMessaging(flutterPlugin: self, channel: channel)
    }

    public static func register(with registrar: FlutterPluginRegistrar) {
        let channel = FlutterMethodChannel(name: "zendesk_messaging", binaryMessenger: registrar.messenger())
        let instance = ZendeskMessagingPlugin(channel: channel)
        registrar.addMethodCallDelegate(instance, channel: channel)
        registrar.addApplicationDelegate(instance)
    }

    public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
        DispatchQueue.main.async {
            self.processMethodCall(call, result: result)
        }
    }

    private func processMethodCall(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
        let method = call.method
        let arguments = call.arguments as? Dictionary<String, Any>

        switch method {
        case "initialize":
            guard let channelKey = arguments?["channelKey"] as? String, !channelKey.isEmpty else {
                result(FlutterError(code: "invalid_argument", message: "channelKey is required", details: nil))
                return
            }
            zendeskMessaging?.initialize(channelKey: channelKey, flutterResult: result)

        case "show":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.show(
                rootViewController: getRootViewController(),
                viewMode: arguments?["viewMode"] as? String,
                exitAction: arguments?["exitAction"] as? String,
                flutterResult: result
            )

        case "showConversation":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            guard let conversationId = arguments?["conversationId"] as? String, !conversationId.isEmpty else {
                result(FlutterError(code: "invalid_argument", message: "conversationId is required", details: nil))
                return
            }
            zendeskMessaging?.showConversation(
                conversationId: conversationId,
                rootViewController: getRootViewController(),
                viewMode: arguments?["viewMode"] as? String,
                exitAction: arguments?["exitAction"] as? String,
                isClosed: arguments?["isClosed"] as? Bool ?? false,
                flutterResult: result
            )

        case "showConversationList":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.showConversationList(
                rootViewController: getRootViewController(),
                viewMode: arguments?["viewMode"] as? String,
                flutterResult: result
            )

        case "startNewConversation":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.startNewConversation(
                rootViewController: getRootViewController(),
                viewMode: arguments?["viewMode"] as? String,
                exitAction: arguments?["exitAction"] as? String,
                flutterResult: result
            )

        case "loginUser":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            let jwt: String = arguments?["jwt"] as? String ?? ""
            zendeskMessaging?.loginUser(jwt: jwt, flutterResult: result)

        case "logoutUser":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.logoutUser(flutterResult: result)

        case "getCurrentUser":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.getCurrentUser(flutterResult: result)

        case "getUnreadMessageCount":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            result(handleMessageCount())

        case "getUnreadMessageCountForConversation":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            guard let conversationId = arguments?["conversationId"] as? String, !conversationId.isEmpty else {
                result(FlutterError(code: "invalid_argument", message: "conversationId is required", details: nil))
                return
            }
            result(zendeskMessaging?.getUnreadMessageCountForConversation(conversationId: conversationId) ?? 0)

        case "listenUnreadMessages":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.listenMessageCountChanged()
            result(nil)

        case "getConnectionStatus":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            result(zendeskMessaging?.getConnectionStatus() ?? "unknown")

        case "isInitialized":
            result(handleInitializedStatus())

        case "isLoggedIn":
            result(handleLoggedInStatus())

        case "setConversationTags":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            let tags: [String] = arguments?["tags"] as? [String] ?? []
            zendeskMessaging?.setConversationTags(tags: tags)
            result(nil)

        case "clearConversationTags":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.clearConversationTags()
            result(nil)

        case "setConversationFields":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            let fields: [String: String] = arguments?["fields"] as? [String: String] ?? [:]
            zendeskMessaging?.setConversationFields(fields: fields)
            result(nil)

        case "clearConversationFields":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.clearConversationFields()
            result(nil)

        case "invalidate":
            if !isInitialized {
                debugLog("\(TAG) - Messaging is already on an invalid state\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            zendeskMessaging?.invalidate()
            result(nil)

        // ================================================================
        // Locale
        // ================================================================

        case "setLocale":
            // No isInitialized check — setLocale only writes AppleLanguages,
            // which iOS reads at app launch, so it applies from the next launch.
            guard let locale = arguments?["locale"] as? String, !locale.isEmpty else {
                result(FlutterError(code: "invalid_argument", message: "locale is required", details: nil))
                return
            }
            zendeskMessaging?.setLocale(locale: locale)
            result(nil)

        // ================================================================
        // Links
        // ================================================================

        case "closeMessaging":
            zendeskMessaging?.closeMessaging(rootViewController: getRootViewController(), flutterResult: result)

        case "setHandledLinkHosts":
            // No isInitialized check: the hosts are also applied after initialize.
            guard let hosts = arguments?["hosts"] as? [String] else {
                result(FlutterError(code: "invalid_argument", message: "hosts is required", details: nil))
                return
            }
            zendeskMessaging?.setHandledLinkHosts(hosts)
            result(nil)

        // ================================================================
        // Push Notifications
        // ================================================================

        case "updatePushNotificationToken":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            guard let token = arguments?["token"] as? String, !token.isEmpty else {
                result(FlutterError(code: "invalid_argument", message: "token is required", details: nil))
                return
            }
            zendeskMessaging?.updatePushNotificationTokenString(token)
            result(nil)

        case "shouldBeDisplayed":
            guard let messageData = arguments?["messageData"] as? [String: Any] else {
                result(FlutterError(code: "invalid_argument", message: "messageData is required", details: nil))
                return
            }
            let responsibility = zendeskMessaging?.shouldBeDisplayed(messageData) ?? "unknown"
            result(responsibility)

        case "handleNotification":
            guard let messageData = arguments?["messageData"] as? [String: Any] else {
                result(FlutterError(code: "invalid_argument", message: "messageData is required", details: nil))
                return
            }
            let handled = zendeskMessaging?.handleNotification(messageData) ?? false
            result(handled)

        case "handleNotificationTap":
            if !isInitialized {
                debugLog("\(TAG) - Messaging needs to be initialized first.\n")
                reportNotInitializedFlutterError(result: result)
                return
            }
            guard let messageData = arguments?["messageData"] as? [String: Any] else {
                result(FlutterError(code: "invalid_argument", message: "messageData is required", details: nil))
                return
            }
            zendeskMessaging?.handleNotificationTap(
                messageData,
                rootViewController: getRootViewController()
            ) { success in
                result(nil)
            }

        default:
            result(FlutterMethodNotImplemented)
        }
    }

    private func handleMessageCount() -> Int {
        return zendeskMessaging?.getUnreadMessageCount() ?? 0
    }

    private func handleInitializedStatus() -> Bool {
        return isInitialized
    }

    private func handleLoggedInStatus() -> Bool {
        return isLoggedIn
    }

    private func getRootViewController() -> UIViewController? {
        // Scene-based window resolution (supports UISceneDelegate)
        let windowScenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        // A scene-based app has no delegate window, so a scene that is not foreground yet still beats nil.
        let windowScene = windowScenes.first(where: { $0.activationState == .foregroundActive })
            ?? windowScenes.first(where: { $0.activationState == .foregroundInactive })
            ?? windowScenes.first

        if let windowScene = windowScene {
            let keyWindow = windowScene.windows.first(where: { $0.isKeyWindow })
                ?? windowScene.windows.first
            return keyWindow?.rootViewController
        }

        // Fallback for non-scene setups
        return UIApplication.shared.delegate?.window??.rootViewController
    }

    private func reportNotInitializedFlutterError(result: FlutterResult) {
        result(FlutterError(
            code: "not_initialized",
            message: "Zendesk SDK needs to be initialized first",
            details: nil)
        )
    }
}
