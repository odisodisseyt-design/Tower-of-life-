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
                val plan = NpcPlanner.choosePlan(
                    facts = mapOf("location" to npc.locationId),
                    goals = listOf(NpcGoal(goalId, 10, listOf(NpcCondition("location", destination)))),
                    actions = actions
                )

                val firstStep = plan?.actions?.firstOrNull()
                val nextLocation = firstStep?.effects
                    ?.firstOrNull { it.key == "location" }
                    ?.value
                    ?.takeIf { byId.containsKey(it) }

                npc.copy(
                    locationId = nextLocation ?: npc.locationId,
                    currentGoalId = if (plan == null) null else goalId,
                    planActionIds = plan?.actions?.drop(1)?.map { it.id } ?: emptyList()
                )
            }
        }
    }
}
