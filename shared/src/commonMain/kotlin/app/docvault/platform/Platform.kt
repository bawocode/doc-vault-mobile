package app.docvault.platform

enum class PlatformKind { Android, Ios }

/** Drives the small set of platform-adaptive UI details in HO-2 (tab bar, sheets, back). */
expect val currentPlatform: PlatformKind
