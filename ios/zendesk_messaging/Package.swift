// swift-tools-version: 5.9
// The swift-tools-version declares the minimum version of Swift required to build this package.

import PackageDescription

let package = Package(
  name: "zendesk_messaging",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(name: "zendesk-messaging", targets: ["zendesk_messaging"])
  ],
  dependencies: [
    // Flutter is provided as a Swift package by the Flutter tool (Flutter 3.44+).
    .package(name: "FlutterFramework", path: "../FlutterFramework"),
    // Pinned to match the CocoaPods podspec (ZendeskSDKMessaging 2.41.0) so
    // both dependency managers resolve to the same native SDK version.
    .package(url: "https://github.com/zendesk/sdk_messaging_ios", exact: "2.41.0"),
    // 2.41.0 requires these with open "from:" ranges; pin them to the versions it resolves with.
    .package(url: "https://github.com/zendesk/sdk_analytics_kit_ios", exact: "1.1.0"),
    .package(url: "https://github.com/zendesk/sdk_conversation_kit_ios", exact: "15.1.0"),
    .package(url: "https://github.com/zendesk/sdk_core_utilities_ios", exact: "8.2.0"),
    .package(url: "https://github.com/zendesk/sdk_faye_client_ios", exact: "1.17.0"),
    .package(url: "https://github.com/zendesk/sdk_guide_kit_ios", exact: "2.12.0"),
    .package(url: "https://github.com/zendesk/sdk_http_client_ios", exact: "0.22.0"),
    .package(url: "https://github.com/zendesk/sdk_logger_ios", exact: "0.12.0"),
    .package(url: "https://github.com/zendesk/sdk_socket_client_ios", exact: "1.15.0"),
    .package(url: "https://github.com/zendesk/sdk_storage_ios", exact: "1.7.0"),
    .package(url: "https://github.com/zendesk/sdk_ui_components_ios", exact: "15.1.0"),
    .package(url: "https://github.com/zendesk/sdk_zendesk_ios", exact: "3.19.0")
  ],
  targets: [
    .target(
      name: "zendesk_messaging",
      dependencies: [
        .product(name: "FlutterFramework", package: "FlutterFramework"),
        .product(name: "ZendeskSDKMessaging", package: "sdk_messaging_ios"),
        // SwiftPM ignores a dependency's pin unless a target uses its product.
        .product(name: "ZendeskSDKAnalyticsKit", package: "sdk_analytics_kit_ios"),
        .product(name: "ZendeskSDKConversationKit", package: "sdk_conversation_kit_ios"),
        .product(name: "ZendeskSDKCoreUtilities", package: "sdk_core_utilities_ios"),
        .product(name: "ZendeskSDKFayeClient", package: "sdk_faye_client_ios"),
        .product(name: "ZendeskSDKGuideKit", package: "sdk_guide_kit_ios"),
        .product(name: "ZendeskSDKHTTPClient", package: "sdk_http_client_ios"),
        .product(name: "ZendeskSDKLogger", package: "sdk_logger_ios"),
        .product(name: "ZendeskSDKSocketClient", package: "sdk_socket_client_ios"),
        .product(name: "ZendeskSDKStorage", package: "sdk_storage_ios"),
        .product(name: "ZendeskSDKUIComponents", package: "sdk_ui_components_ios"),
        .product(name: "ZendeskSDK", package: "sdk_zendesk_ios")
      ]
    )
  ]
)
