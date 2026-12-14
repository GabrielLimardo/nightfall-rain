package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Test

class DataWipeTest {
    @Test fun keepsOnlyPurchaseState() {
        val all = mapOf("plus" to true, "paywallSince" to 5L, "graceUntil" to 9L, "mixes" to "[]", "volume" to 0.5f, "wakeEnabled" to true)
        assertEquals(mapOf("plus" to true, "paywallSince" to 5L, "graceUntil" to 9L), DataWipe.kept(all))
    }
    @Test fun emptyPrefsKeepNothing() {
        assertEquals(emptyMap<String, Any>(), DataWipe.kept(mapOf("sound" to "suave")))
    }
}
