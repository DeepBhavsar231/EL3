package com.bitchat.android.mesh

import org.junit.Assert.*
import org.junit.Test

class RelayDecisionLoggerTest {
    @Test fun `scored decisions log numeric score and header only once`() {
        val lines = mutableListOf<String>()
        val logger = RelayDecisionLogger({ lines.add(it) }, { false })
        val entry = RelayDecisionLogger.Entry(1000, "synthetic", RelayMode.OPTIMIZED,
            "SCORED_TOP_K", .75, 2, "synthetic-model")
        logger.log(entry)
        logger.log(entry.copy(outcome = "FALLBACK_MODEL_ERROR", score = Double.NaN, selectedCount = null))
        assertEquals(3, lines.size)
        assertEquals(7, lines[0].trimEnd().split(',').size)
        val fields = lines[1].trimEnd().split(',')
        assertEquals("SCORED_TOP_K", fields[3])
        assertEquals("0.75", fields[4])
        assertEquals("2", fields[5])
        assertEquals("", lines[2].split(',')[4])
        RelayDecisionLogger({ error("synthetic failure") }, { false }).log(entry)
    }
}
