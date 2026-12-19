/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.AppInfo
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * What playback has been doing lately, for a bug report. Everything is scrubbed on the way in: an
 * address keeps only its host, and cookies, tokens, IPs, emails and the Windows user name never get
 * as far as the list.
 */
object StreamLog {
    private const val Kept = 200
    private val lines = ArrayDeque<String>()
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun add(line: String) {
        val clean = scrub(line)
        println(clean)
        synchronized(lines) {
            lines += "${LocalTime.now().format(clock)}  $clean"
            while (lines.size > Kept) lines.removeFirst()
        }
    }

    /** The whole log with the build it came from, ready for the clipboard. */
    fun text(): String {
        val kept = synchronized(lines) { lines.toList() }
        return (listOf("Exhale for Windows ${AppInfo.VERSION} (${AppInfo.commit})", "") + kept).joinToString("\n")
    }

    internal fun scrub(text: String): String = text
        .replace(Url) { "${it.groupValues[1]}${it.groupValues[2]}/…" }
        .replace(Secret) { "${it.groupValues[1]}=…" }
        .replace(Email, "<email>")
        .replace(UserFolder) { "${it.groupValues[1]}<user>" }
        .replace(Ipv4, "<ip>")
        .replace(Ipv6, "<ip>")

    private val Url = Regex("""(https?://)(?:[^/\s@]*@)?([^/\s:?"]+)[^\s"]*""", RegexOption.IGNORE_CASE)
    private val Secret = Regex(
        """\b((?:__Secure-)?[13]?P?SAPISID|SID|HSID|SSID|APISID|LOGIN_INFO|cookie|authorization|access_token|refresh_token|token|pot|visitorData|api_key|password|sig|signature)\s*[=:]\s*(?:Bearer\s+)?[^\s;,&]+""",
        RegexOption.IGNORE_CASE,
    )
    private val Email = Regex("""[\w.+-]+@[\w-]+\.[\w.]+""")
    private val UserFolder = Regex("""([A-Za-z]:[\\/]Users[\\/])[^\\/\s"]+""", RegexOption.IGNORE_CASE)
    private val Ipv4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")
    private val Ipv6 = Regex("""\b(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{0,4}\b""", RegexOption.IGNORE_CASE)
}
