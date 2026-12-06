package com.toweroflife.game

/**
 * Advances every living NPC through the same planner.
 * A schedule describes a preferred destination; it is not a teleport command.
 * One simulated time step permits at most one edge traversal.
 */
object NpcSimulation {
    fun advance(npcs: List<Npc>, locations: List<Location>, timeSlot: String): List<Npc> {
        val byId = locations.associateBy { it.id }
        val actions = locations
            .flatMap { location ->
                location.exits
                    .filter { destination -> byId.containsKey(destination) }
                    .distinct()
                    .map { destination ->
                        NpcPlanAction(
                            id = "move:" + location.id + "->" + destination,
                            preconditions = listOf(NpcCondition("location", location.id)),
                            effects = listOf(NpcEffect("location", destination)),
                            cost = 1
                        )
                    }
            }
            .sortedBy { it.id }

        return npcs.map { npc ->
            if (npc.status == "dead" || npc.status == "unconscious") {
                npc.copy(currentGoalId = null, planActionIds = emptyList())
            } else {
                val destination = npc.schedule[timeSlot]
                    ?.takeIf { byId.containsKey(it) }
                    ?: return@map npc.copy(currentGoalId = null, planActionIds = emptyList())

                val goalId = "schedule:" + destination
                val facts = mapOf("location" to npc.locationId)
                val savedAction = if (npc.currentGoalId == goalId) {
                    npc.planActionIds.firstOrNull()?.let { id -> actions.firstOrNull { it.id == id } }
                        ?.takeIf { action ->
                            action.preconditions.all { condition ->
                                val matches = facts[condition.key] == condition.value
                                if (condition.negated) !matches else matches
                            }
                        }
                } else null

                val plan = if (savedAction == null) {
                    NpcPlanner.choosePlan(
                        facts = facts,
                        goals = listOf(NpcGoal(goalId, 10, listOf(NpcCondition("location", destination)))),
                        actions = actions
                    )
                } else null

                val actionToExecute = savedAction ?: plan?.actions?.firstOrNull()
                val nextLocation = actionToExecute?.effects
                    ?.firstOrNull { it.key == "location" }
                    ?.value
                    ?.takeIf { byId.containsKey(it) }

                val remainingPlan = when {
                    savedAction != null -> npc.planActionIds.drop(1)
                    plan != null -> plan.actions.drop(1).map { it.id }
                    else -> emptyList()
                }

                npc.copy(
                    locationId = nextLocation ?: npc.locationId,
                    currentGoalId = if (savedAction != null || plan != null) goalId else null,
                    planActionIds = remainingPlan
                )
            }
        }
    }
}
