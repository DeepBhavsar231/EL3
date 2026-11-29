package com.bitchat.android.mesh

import org.junit.Assert.*
import org.junit.Test

class RelayModelTest {
    @Test fun `Kotlin scores match Python model vectors including missing and threshold cases`() {
        val stream = checkNotNull(javaClass.getResourceAsStream("/mesh/relay_model_golden.csv"))
        stream.bufferedReader().use { reader ->
            val lines = reader.readLines()
            assertEquals(RelayModel.featureOrder + "score", lines.first().split(','))
            assertTrue(lines.size > 25)
            lines.drop(1).filter { it.isNotBlank() }.forEach { line ->
                val fields = line.split(',').map { it.toDouble() }
                val score = checkNotNull(RelayModel.score(fields.dropLast(1).toDoubleArray()))
                assertEquals(fields.last(), score, 1e-12)
            }
        }
    }

    @Test fun `bad shape infinity and unavailable radio feature do not return usable scores`() {
        assertNull(RelayModel.score(doubleArrayOf(1.0)))
        assertNull(RelayModel.score(DoubleArray(12) { Double.POSITIVE_INFINITY }))
        assertNull(ModelRelayScorer().score(RelayFeatures(5, 10)))
        assertNull(ModelRelayScorer().score(RelayFeatures(5, 10, rssi = 12)))
        assertNull(ModelRelayScorer().score(RelayFeatures(5, 10, rssi = -60, transport = "unknown")))
    }
}
