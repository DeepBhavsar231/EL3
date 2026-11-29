package com.bitchat.android.mesh

/** Generated local model. Feature order is a versioned contract; demo scores are synthetic. */
object RelayModel {
    const val VERSION = "phase3-synthetic-155ec5695a9a"
    const val DATA_SOURCE = "synthetic"
    val featureOrder: List<String> = listOf("rssi", "my_battery", "direct_neighbours", "network_size", "ttl", "hops_est", "transport", "priority", "copy_count", "candidate_battery", "connection_duration_ms", "previous_send_success")
    private data class Tree(val left: IntArray, val right: IntArray, val feature: IntArray, val threshold: DoubleArray, val probability: DoubleArray)
    private val trees = arrayOf(
        Tree(intArrayOf(1, 2, 3, 4, -1, -1, 7, -1, -1, 10, 11, -1, -1, 14, -1, -1, 17, 18, 19, -1, -1, 22, -1, -1, 25, 26, -1, -1, 29, -1, -1), intArrayOf(16, 9, 6, 5, -1, -1, 8, -1, -1, 13, 12, -1, -1, 15, -1, -1, 24, 21, 20, -1, -1, 23, -1, -1, 28, 27, -1, -1, 30, -1, -1), intArrayOf(0, 2, 1, 4, -2, -2, 3, -2, -2, 0, 3, -2, -2, 1, -2, -2, 1, 4, 2, -2, -2, 3, -2, -2, 5, 2, -2, -2, 1, -2, -2), doubleArrayOf(-75.5, 5.5, 88.5, 6.5, -2.0, -2.0, 8.5, -2.0, -2.0, -77.5, 16.5, -2.0, -2.0, 63.5, -2.0, -2.0, 20.5, 3.5, 3.5, -2.0, -2.0, 9.5, -2.0, -2.0, 5.5, 1.5, -2.0, -2.0, 37.5, -2.0, -2.0), doubleArrayOf(0.39305555555555555, 0.07312614259597806, 0.09393939393939393, 0.0798611111111111, 0.08949416342412451, 0.0, 0.19047619047619047, 0.5, 0.11764705882352941, 0.041474654377880185, 0.029850746268656716, 0.0, 0.058823529411764705, 0.1875, 0.125, 0.25, 0.5890257558790594, 0.05555555555555555, 0.024390243902439025, 0.06060606060606061, 0.0, 0.0875, 0.23076923076923078, 0.05970149253731343, 0.707250341997264, 0.8292682926829268, 0.07692307692307693, 0.9385474860335196, 0.0603448275862069, 0.2631578947368421, 0.020618556701030927)),
    )

    fun score(features: DoubleArray): Double? {
        if (features.size != featureOrder.size || features.any { it.isInfinite() }) return null
        // sklearn tree inputs are float32, including values near a split threshold.
        val values = features.map { if (it.isNaN()) -999.0 else it.toFloat().toDouble() }
        if (values.any { !it.isFinite() }) return null
        var score = 0.0
        for (tree in trees) {
            var node = 0
            while (tree.left[node] != -1) {
                node = if (values[tree.feature[node]] <= tree.threshold[node]) tree.left[node] else tree.right[node]
            }
            score += tree.probability[node]
        }
        return score / trees.size
    }
}
