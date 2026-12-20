package com.swarplay.core

/** Recommendations use measured capabilities eventually; example inputs in the UI are not measurements. */
object MappingRecommender {
    fun recommend(
        capabilities: List<Capability>,
        actions: List<GameAction>,
        usageFrequency: Map<GameAction, Double> = emptyMap()
    ): List<Mapping> {
        val remaining = capabilities.filter { it.permitted && it.reliability >= 0.70 }.toMutableList()
        return actions.distinct().mapNotNull { action ->
            val frequency = (usageFrequency[action] ?: 0.5).coerceIn(0.0, 1.0)
            val best = remaining.maxByOrNull {
                it.reliability - it.accidentalActivation * 0.5 - it.effort * (0.15 + 0.55 * frequency)
            } ?: return@mapNotNull null
            remaining.removeAll { it.cue == best.cue } // Repeated measurements are still one input.
            Mapping(action, best.cue)
        }
    }
}
