package com.on3dmr.app.browser

import android.content.Context
import android.net.Uri

class AdBlocker(context: Context) {

    private val blockedHosts = HashSet<String>()

    @Volatile
    var enabled: Boolean = true

    init {
        runCatching {
            context.assets.open("adblock_hosts.txt").bufferedReader().useLines { lines ->
                lines.map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("!") }
                    .forEach { line ->
                        val host = line
                            .removePrefix("||")
                            .substringBefore('^')
                            .substringBefore('/')
                            .trim()
                            .lowercase()
                        if (host.isNotEmpty()) blockedHosts.add(host)
                    }
            }
        }
    }

    val size: Int get() = blockedHosts.size

    fun shouldBlock(url: String): Boolean {
        if (!enabled || blockedHosts.isEmpty()) return false
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
        return blockedHosts.any { blocked -> host == blocked || host.endsWith(".$blocked") }
    }
}
