package com.toweroflife.game

import java.util.PriorityQueue

/**
 * A small deterministic GOAP planner shared by all NPCs.
 *
 * The planner only proposes an action sequence. GameEngine remains responsible
 * for checking and applying every action to the real world state.
 */
data class NpcCondition(
    val key: String,
    val value: String,
    val negated: Boolean = false
)

data class NpcEffect(
    val key: String,
    val value: String? = null,
    val remove: Boolean = false
)

data class NpcPlanAction(
    val id: String,
    val preconditions: List<NpcCondition>,
    val effects: List<NpcEffect>,
    val cost: Int = 1
)

data class NpcGoal(
    val id: String,
    val priority: Int,
    val conditions: List<NpcCondition>
)

data class NpcPlan(
    val goalId: String,
    val actions: List<NpcPlanAction>,
    val cost: Int,
    val score: Long
)

object NpcPlanner {
    private const val DEFAULT_MAX_DEPTH = 8
    private const val DEFAULT_MAX_EXPANSIONS = 512
    private const val PRIORITY_WEIGHT = 1_000L

    private data class SearchNode(
        val facts: Map<String, String>,
        val actions: List<NpcPlanAction>,
        val cost: Int,
        val pathKey: String
    )

    /**
     * Selects the best reachable goal and returns a deterministic plan.
     * Higher goal priority wins; plan cost breaks ties between otherwise equal goals.
     */
    fun choosePlan(
        facts: Map<String, String>,
        goals: List<NpcGoal>,
        actions: List<NpcPlanAction>,
        maxDepth: Int = DEFAULT_MAX_DEPTH,
        maxExpansions: Int = DEFAULT_MAX_EXPANSIONS
    ): NpcPlan? {
        require(maxDepth > 0)
        require(maxExpansions > 0)

        val availableActions = actions
            .filter { it.id.isNotBlank() && it.cost > 0 }
            .distinctBy { it.id }
            .sortedBy { it.id }

        return goals
            .filter { it.id.isNotBlank() && it.priority > 0 }
            .sortedBy { it.id }
            .mapNotNull { goal ->
                val path = findPlan(facts, goal, availableActions, maxDepth, maxExpansions)
                    ?: return@mapNotNull null
                val score = goal.priority.toLong() * PRIORITY_WEIGHT - path.cost
                NpcPlan(goal.id, path.actions, path.cost, score)
            }
            .sortedWith(
                compareByDescending<NpcPlan> { it.score }
                    .thenBy { it.goalId }
                    .thenBy { it.actions.joinToString("|") { action -> action.id } }
            )
            .firstOrNull()
    }

    private fun findPlan(
        initialFacts: Map<String, String>,
        goal: NpcGoal,
        actions: List<NpcPlanAction>,
        maxDepth: Int,
        maxExpansions: Int
    ): SearchNode? {
        if (satisfies(initialFacts, goal.conditions)) {
            return SearchNode(initialFacts, emptyList(), 0, "")
        }

        val queue = PriorityQueue<SearchNode>(
            compareBy<SearchNode> { it.cost }
                .thenBy { it.actions.size }
                .thenBy { it.pathKey }
        )
        val bestCostByState = mutableMapOf<String, Int>()
        val start = SearchNode(initialFacts.toSortedMap(), emptyList(), 0, "")
        queue.add(start)
        bestCostByState[stateKey(start.facts)] = 0

        var expanded = 0
        while (queue.isNotEmpty() && expanded < maxExpansions) {
            val current = queue.remove()
            expanded++

            if (satisfies(current.facts, goal.conditions)) return current
            if (current.actions.size >= maxDepth) continue

            for (action in actions) {
                if (!satisfies(current.facts, action.preconditions)) continue

                val nextFacts = applyEffects(current.facts, action.effects)
                if (nextFacts == current.facts) continue

                val nextCost = current.cost + action.cost
                val key = stateKey(nextFacts)
                val previousBest = bestCostByState[key]
                if (previousBest != null && previousBest <= nextCost) continue

                val nextActions = current.actions + action
                val pathKey = nextActions.joinToString("|") { it.id }
                bestCostByState[key] = nextCost
                queue.add(SearchNode(nextFacts, nextActions, nextCost, pathKey))
            }
        }
        return null
    }

    private fun satisfies(facts: Map<String, String>, conditions: List<NpcCondition>): Boolean =
        conditions.all { condition ->
            val matches = facts[condition.key] == condition.value
            if (condition.negated) !matches else matches
        }

    private fun applyEffects(
        facts: Map<String, String>,
        effects: List<NpcEffect>
    ): Map<String, String> {
        val updated = facts.toMutableMap()
        effects.forEach { effect ->
            if (effect.remove) updated.remove(effect.key)
            else if (effect.value != null) updated[effect.key] = effect.value
        }
        return updated.toSortedMap()
    }

    private fun stateKey(facts: Map<String, String>): String =
        facts.toSortedMap().entries.joinToString("\u001f") { "${it.key}= ${it.value}" }
}
