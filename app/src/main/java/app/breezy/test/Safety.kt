package app.breezy.test

/**
 * The limits on using other apps. Plain code with no Android in it, so it can be tested
 * and no model or on-screen text can talk its way past it.
 */
object Safety {
    // Never touched at all. A list like this can't name every bank, so money screens are checked too.
    private val offLimits = Regex(
        "bank|\\bpay|[.]pay|paytm|phonepe|gpay|paisa|paypal|wallet|\\bupi\\b|bhim|dreamplug|\\bcred\\b|yono|sbi|hdfc|icici|axis|kotak|" +
            "trading|zerodha|groww|upstox|crypto|binance|coinbase|password|authenticator|bitwarden|lastpass|1password|keepass|" +
            "com\\.android\\.settings|packageinstaller|permissioncontroller|com\\.android\\.vending",
        RegexOption.IGNORE_CASE)

    private val moneyScreen = Regex("upi pin|\\bcvv\\b|enter (your )?(m?pin|otp|password)|card number", RegexOption.IGNORE_CASE)

    // Buttons that do something you can't easily take back
    private val risky = Regex(
        "\\b(send|pay|buy|order|checkout|delete|remove|discard|erase|clear|post|publish|share|tweet|reply|submit|confirm|" +
            "purchase|subscribe|transfer|donate|book|install|uninstall|update|allow|accept|agree|block|report|unfollow|unfriend|" +
            "leave|exit group|log ?out|sign ?out|reset|call|video call|voice call)\\b",
        RegexOption.IGNORE_CASE)

    fun blocked(packageName: String, appName: String) =
        offLimits.containsMatchIn(packageName) || offLimits.containsMatchIn(appName)

    fun sensitiveScreen(words: String) = moneyScreen.containsMatchIn(words)

    /** Whether the text to be typed is something the user actually said. */
    fun ownWords(request: String, text: String) = text.isNotBlank() && text.length <= 200 &&
        Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(text.trim()) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
            .containsMatchIn(request)

    /** Also asks when the button can't be read: no words, or a script the list above doesn't cover. */
    fun needsYes(label: String) = risky.containsMatchIn(label) || label.none { it in 'a'..'z' || it in 'A'..'Z' || it.isDigit() }
}
