package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Test

class PlusTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private val off = Plus.Paywall(0L, 0L)

    @Test fun sinProductoEsGratis() {
        assertEquals(off, Plus.decide(false, now - 100 * day, now, off))
    }

    @Test fun quienYaTeniaLaAppTiene30Dias() {
        assertEquals(Plus.Paywall(now, now + 30 * day), Plus.decide(true, now - 100 * day, now, off))
    }

    @Test fun instalacionNuevaSinGracia() {
        assertEquals(Plus.Paywall(now, 0L), Plus.decide(true, now - 600_000L, now, off))
    }

    @Test fun laGraciaNoSeReinicia() {
        val cur = Plus.Paywall(now - 10 * day, now + 20 * day)
        assertEquals(cur, Plus.decide(true, now - 100 * day, now, cur))
    }

    @Test fun siSeDesactivaVuelveAGratis() {
        assertEquals(off, Plus.decide(false, now - 100 * day, now, Plus.Paywall(now - day, now + 29 * day)))
    }
}
