package com.ozyern.exhale.canvas

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

/** Optional artist wordmark, shared by the Android and desktop clients. */
object ArtistSignature {
    private const val UA = "Exhale/1.0 (https://github.com/ozyern/exhale)"

    /** What Wikidata calls someone whose signature fits an artist page. */
    private val musicianWords = listOf("singer", "musician", "rapper", "songwriter", "band", "dj", "producer", "composer", "vocalist", "group")

    /**
     * The artist's handwritten signature as an SVG URL. The signature service first; it sleeps when
     * idle and its cold start outlasts the wait, so Wikimedia Commons is asked directly after it:
     * the file named "<artist> signature.svg" (where most of them live, Sabrina Carpenter's
     * included), then the one Wikidata links as the artist's signature.
     */
    suspend fun findUrl(artistName: String): String? {
        val name = artistName.trim()
        if (name.isBlank()) return null
        return withTimeoutOrNull(7_000L) { fromService(name) }
            ?: withTimeoutOrNull(8_000L) { fromCommons(name) ?: fromWikidata(name) }
    }

    private suspend fun fromService(name: String): String? = quietly {
        val response = AppleMusicCatalog.client.get("https://artist-signature.onrender.com/v1/name/${encode(name)}?format=svg&type=handwritten")
        if (response.status.value !in 200..299) return@quietly null
        Json.parseToJsonElement(response.bodyAsText()).jsonObject["signatures"]?.jsonArray
            ?.firstNotNullOfOrNull { item -> item.jsonObject["asset"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.startsWith("https://") } }
    }

    /** The first of [files] (Commons titles, "File:..." ) that exists and is an SVG. */
    private suspend fun commonsSvg(files: List<String>): String? = quietly {
        val titles = files.joinToString("|")
        val body = AppleMusicCatalog.client.get(
            "https://commons.wikimedia.org/w/api.php?action=query&format=json&prop=imageinfo&iiprop=url|mime&titles=${encode(titles)}",
        ) { header("User-Agent", UA) }.bodyAsText()
        val pages = Json.parseToJsonElement(body).jsonObject["query"]?.jsonObject?.get("pages")?.jsonObject ?: return@quietly null
        val found = pages.values.mapNotNull { page ->
            val title = page.jsonObject["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val info = page.jsonObject["imageinfo"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@mapNotNull null
            if (info["mime"]?.jsonPrimitive?.contentOrNull != "image/svg+xml") return@mapNotNull null
            val url = info["url"]?.jsonPrimitive?.contentOrNull?.substringBefore("?")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            title to url
        }.toMap()
        // Keep the order asked for: the plain "signature" file before an "autograph" one.
        files.firstNotNullOfOrNull { wanted -> found.entries.firstOrNull { it.key.equals(wanted, ignoreCase = true) }?.value }
    }

    internal suspend fun fromCommons(name: String): String? =
        commonsSvg(listOf("File:$name signature.svg", "File:$name autograph.svg", "File:$name Signature.svg"))

    internal suspend fun fromWikidata(name: String): String? = quietly {
        val search = AppleMusicCatalog.client.get(
            "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&type=item&limit=3&search=${encode(name)}",
        ) { header("User-Agent", UA) }.bodyAsText()
        // Only an entry that is this name and a musician: a namesake's signature is worse than none.
        val id = Json.parseToJsonElement(search).jsonObject["search"]?.jsonArray?.firstNotNullOfOrNull { hit ->
            val o = hit.jsonObject
            val label = o["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val description = o["description"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
            o["id"]?.jsonPrimitive?.contentOrNull?.takeIf {
                label.equals(name, ignoreCase = true) && musicianWords.any { it in description }
            }
        } ?: return@quietly null
        val claims = AppleMusicCatalog.client.get(
            "https://www.wikidata.org/w/api.php?action=wbgetclaims&format=json&property=P109&entity=$id",
        ) { header("User-Agent", UA) }.bodyAsText()
        val file = Json.parseToJsonElement(claims).jsonObject["claims"]?.jsonObject?.get("P109")?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("mainsnak")?.jsonObject?.get("datavalue")?.jsonObject?.get("value")
            ?.jsonPrimitive?.contentOrNull ?: return@quietly null
        commonsSvg(listOf("File:$file"))
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

    private inline fun <T> quietly(block: () -> T?): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        if (System.getenv("EXHALE_PROBE") == "1") e.printStackTrace()
        null
    }
}
