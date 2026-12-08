// Release builds log nothing.
func debugLog(_ message: String) {
    #if DEBUG
    print(message)
    #endif
}
