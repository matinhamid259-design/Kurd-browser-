package com.example.adblock

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.URI

/**
 * Local host & tracker filter engine modeled on reputable community filter lists
 * (EasyList / EasyPrivacy / Peter Lowe host patterns).
 *
 * Limitations: First-party ads served from the primary site domain or dynamically obfuscated
 * scripts may still appear, and aggressive blocking can occasionally break embedded widgets.
 */
object AdBlockerEngine {
    private val allowedAuthHosts = hashSetOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "apis.google.com",
        "oauth2.googleapis.com",
        "ssl.gstatic.com",
        "myaccount.google.com"
    )

    private val blockedExactHosts = hashSetOf(
        "doubleclick.net",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googleadservices.com",
        "ad.doubleclick.net",
        "stats.g.doubleclick.net",
        "cm.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "pubads.g.doubleclick.net",
        "ads.pubmatic.com",
        "hbopenbid.pubmatic.com",
        "adnxs.com",
        "ib.adnxs.com",
        "criteo.com",
        "static.criteo.net",
        "bidder.criteo.com",
        "taboola.com",
        "cdn.taboola.com",
        "trc.taboola.com",
        "outbrain.com",
        "widgets.outbrain.com",
        "log.outbrain.com",
        "amazon-adsystem.com",
        "aax.amazon-adsystem.com",
        "c.amazon-adsystem.com",
        "rubiconproject.com",
        "fastlane.rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "advertising.com",
        "ads.yahoo.com",
        "analytics.yahoo.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "ads-api.twitter.com",
        "an.facebook.com",
        "pixel.facebook.com",
        "analytics.tiktok.com",
        "ads.tiktok.com",
        "bat.bing.com",
        "scorecardresearch.com",
        "sb.scorecardresearch.com",
        "quantserve.com",
        "pixel.quantserve.com",
        "hotjar.com",
        "static.hotjar.com",
        "mixpanel.com",
        "api.mixpanel.com",
        "segment.io",
        "api.segment.io",
        "cdn.segment.com",
        "amplitude.com",
        "api.amplitude.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "mgid.com",
        "serv.mgid.com",
        "revcontent.com",
        "trends.revcontent.com",
        "sharethrough.com",
        "mediavine.com",
        "scripts.mediavine.com",
        "adthrive.com",
        "moatads.com",
        "z.moatads.com",
        "chartbeat.com",
        "static.chartbeat.com",
        "ping.chartbeat.net",
        "newrelic.com",
        "bam.nr-data.net",
        "js-agent.newrelic.com",
        "omtrdc.net",
        "demdex.net",
        "2mdn.net",
        "s0.2mdn.net"
    )

    private val blockedSubstrings = listOf(
        "/pagead/",
        "/ads/js/",
        "/adserver/",
        "/adservice/",
        "/bannerad",
        "/popunder",
        "googlesyndication.com/pagead"
    )

    fun shouldBlock(requestUrl: String?, pageHost: String?): Boolean {
        if (requestUrl.isNullOrBlank()) return false
        val uri = try {
            URI(requestUrl)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        if (allowedAuthHosts.contains(host)) return false
        // Never block the top-level page host itself when the user explicitly navigates to it.
        if (pageHost != null && host == pageHost.lowercase()) return false

        if (isBlockedHost(host)) return true

        val lowerUrl = requestUrl.lowercase()
        return blockedSubstrings.any { lowerUrl.contains(it) }
    }

    private fun isBlockedHost(host: String): Boolean {
        if (blockedExactHosts.contains(host)) return true
        var idx = host.indexOf('.')
        while (idx != -1 && idx + 1 < host.length) {
            val parent = host.substring(idx + 1)
            if (blockedExactHosts.contains(parent)) return true
            idx = host.indexOf('.', idx + 1)
        }
        return false
    }

    fun emptyBlockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}
