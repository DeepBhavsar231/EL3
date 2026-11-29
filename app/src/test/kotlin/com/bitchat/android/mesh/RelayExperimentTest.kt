package com.bitchat.android.mesh

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class RelayExperimentTest {
    @Test fun `random mode follows seeded p one half even for high ttl and small networks`() {
        val experiment = RelayExperiment(Random(42))
        val reference = Random(42)
        repeat(100) {
            assertEquals(reference.nextDouble() < .5,
                experiment.shouldRelay(RelayMode.RANDOM, RelayFeatures(7, 2)))
        }
    }

    @Test fun `flooding preserves all probability tiers`() {
        listOf(2 to 1.0, 10 to 1.0, 30 to .85, 50 to .7, 100 to .55, 101 to .4).forEach { (size, p) ->
            val experiment = RelayExperiment(Random(17))
            val reference = Random(17)
            repeat(100) {
                assertEquals(if (p == 1.0) true else reference.nextDouble() < p,
                    experiment.shouldRelay(RelayMode.FLOODING, RelayFeatures(3, size)))
            }
        }
    }

    @Test fun `high ttl flooding is deterministic`() {
        repeat(100) {
            assertTrue(RelayExperiment(Random(it)).shouldRelay(RelayMode.FLOODING, RelayFeatures(4, 1000)))
        }
    }

    @Test fun `optimized fallback and absent failing or negative scorers preserve flooding`() {
        listOf<RelayScorer?>(null, RelayScorer { error("synthetic failure") }, RelayScorer { -1.0 }).forEach { scorer ->
            val flooding = RelayExperiment(Random(71))
            val optimized = RelayExperiment(Random(71))
            repeat(100) {
                assertEquals(flooding.shouldRelay(RelayMode.FLOODING, RelayFeatures(2, 60)),
                    optimized.shouldRelay(RelayMode.OPTIMIZED, RelayFeatures(2, 60), scorer))
            }
        }
    }
}
