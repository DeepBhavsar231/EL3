package com.bitchat.android.mesh

import org.junit.Assert.*
import org.junit.Test

class RelayCandidateLoggerTest {
    private fun decision(candidates: List<RelayCandidateFeatures>) = RelayCandidateLogger.Decision(
        1000, "synthetic-message", "synthetic-decision", RelayMode.FLOODING, 6, 3, candidates, 80
    )

    @Test fun `candidate rows share decision and omit identities with unknowns blank`() {
        val lines = mutableListOf<String>()
        val logger = RelayCandidateLogger({ lines.add(it) }, { false })
        logger.log(decision(listOf(RelayCandidateFeatures(-60, connectionDurationMs = 500))))
        logger.log(decision(emptyList()))
        assertEquals(3, lines.size)
        assertEquals(17, lines[0].trimEnd().split(',').size)
        val fields = lines[1].trimEnd().split(',')
        assertEquals(17, fields.size)
        assertEquals("synthetic-decision", fields[2])
        assertEquals("0", fields[3])
        assertEquals("-60", fields[5])
        assertEquals("80", fields[6])
        assertEquals("", fields[13])
        assertEquals("", fields[14])
        assertEquals("500", fields[15])
        assertEquals("", fields[16])
        assertEquals("", lines[2].split(',')[3])
    }

    @Test fun `populated sink does not repeat header and handles failures`() {
        val lines = mutableListOf<String>()
        RelayCandidateLogger({ lines.add(it) }, { true }).log(decision(emptyList()))
        assertEquals(1, lines.size)
        RelayCandidateLogger({ error("synthetic failure") }, { false }).log(decision(emptyList()))
    }

    @Test fun `CSV delimiters are sanitized and success is numeric`() {
        val lines = mutableListOf<String>()
        RelayCandidateLogger({ lines.add(it) }, { true }).log(
            decision(listOf(RelayCandidateFeatures(previousSendSuccess = true))).copy(messageId = "synthetic,\nvalue")
        )
        assertEquals(17, lines.single().trimEnd().split(',').size)
        assertTrue(lines.single().contains("synthetic; value"))
        assertEquals("1", lines.single().trimEnd().split(',').last())
    }
}
