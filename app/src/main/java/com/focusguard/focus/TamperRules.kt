package com.focusguard.focus

/** What is on screen, as far as the accessibility service can tell. */
data class ScreenInfo(val packageName: String, val className: String, val texts: List<String>)

/** What marks a page as being about FocusGuard. */
data class Identity(
    val label: String,
    /** Long sentences only FocusGuard's own settings pages show. */
    val accessibilityDescription: String,
    val adminDescription: String,
    /** "Force stop", "Uninstall" and so on, in the phone's language. */
    val actionWords: Set<String>,
    val adminActive: Boolean
)

/**
 * Recognises only the pages that switch FocusGuard off. Lists, other apps' pages
 * and the rest of Settings are left alone; when unsure, the answer is no.
 */
object TamperRules {
    private val settingsPackages = setOf(
        "com.android.settings", "com.samsung.accessibility", "com.miui.securitycenter"
    )

    fun isCandidate(packageName: String): Boolean =
        packageName in settingsPackages || "packageinstaller" in packageName

    fun disablesUs(screen: ScreenInfo, us: Identity): Boolean {
        val namesUs = screen.texts.any { it.trim().equals(us.label, ignoreCase = true) }
        if ("packageinstaller" in screen.packageName) {
            // Installing an update shows the same name, so require an uninstall screen.
            return screen.className.contains("Uninstall") &&
                screen.texts.any { it.contains(us.label, ignoreCase = true) }
        }
        if (screen.packageName !in settingsPackages) return false

        fun shows(sentence: String) = screen.texts.any { sentence in it }
        val accessibilityPage = shows(us.accessibilityDescription)
        val adminPage = us.adminActive &&
            (shows(us.adminDescription) || (namesUs && "DeviceAdminAdd" in screen.className))
        val appInfoPage = namesUs &&
            screen.texts.any { text -> us.actionWords.any { it.equals(text.trim(), ignoreCase = true) } }
        return accessibilityPage || adminPage || appInfoPage
    }
}
