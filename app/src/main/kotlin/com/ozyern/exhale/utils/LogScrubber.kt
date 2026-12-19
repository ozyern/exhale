package com.ozyern.exhale.utils

/** Takes out of a log what would let its reader act as the listener: signed addresses, tokens and cookies. */
internal object LogScrubber {
    // A stream's whole query is its signature, its caller's address and its expiry; the host says which source it was.
    private val signedUrl = Regex("""(https?://[^\s"'<>?]+)\?[^\s"'<>]+""")
    private val header = Regex("""(?i)\b(authorization|proxy-authorization|cookie|set-cookie|x-goog-visitor-id|x-goog-authuser)\b\s*[:=]\s*[^\r\n]+""")
    private val secret = Regex(
        """(?i)\b([a-z_]*(?:access_?token|refresh_?token|id_?token|po_?token|api_?key|client_?secret|password|session_?id|sapisid\w*|visitor_?data|datasyncid))\b(["']?\s*[:=]\s*["']?)[^\s"',;&)]+""",
    )
    private val bearer = Regex("""(?i)\bbearer\s+[\w.~+/=-]{12,}""")
    private val email = Regex("""[\w.+-]+@[\w-]+\.[\w.-]+""")

    fun scrub(text: String): String = text
        .replace(signedUrl) { "${it.groupValues[1]}?[removed]" }
        .replace(header) { "${it.groupValues[1]}: [removed]" }
        .replace(bearer, "Bearer [removed]")
        .replace(secret) { "${it.groupValues[1]}${it.groupValues[2]}[removed]" }
        .replace(email, "[email]")
}
