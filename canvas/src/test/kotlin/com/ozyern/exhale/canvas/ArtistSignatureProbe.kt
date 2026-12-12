package com.ozyern.exhale.canvas

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.Assert.assertTrue

/** Live lookups against Wikimedia; run with EXHALE_PROBE=1. */
class ArtistSignatureProbe {
    @Test
    fun commonsAndWikidataFindSignatures() = runBlocking {
        assumeTrue(System.getenv("EXHALE_PROBE") == "1")
        val sabrina = ArtistSignature.fromCommons("Sabrina Carpenter")
        println("Sabrina (Commons): $sabrina")
        assertTrue(sabrina?.endsWith("Sabrina_Carpenter_signature.svg") == true)
        val taylor = ArtistSignature.fromWikidata("Taylor Swift")
        println("Taylor (Wikidata): $taylor")
        assertTrue(taylor?.contains(".svg") == true)
        println("Nobody: ${ArtistSignature.fromCommons("Zzqx Nonexistent Artist")}")
    }
}
