package com.toweroflife.game

/**
 * Advances every living NPC through the same planner.
 * A schedule describes a preferred destination; it is not a teleport command.
 * NPCs get one connected move per simulated half-hour, and immediately re-evaluate
 * their goal when a schedule time block changes.
 */
object NpcSimulation {
    fun advance(
        npcs: List<Npc>,
        locations: List<Location>,
        fromMinutes: Long,
        toMinutes: Long
    ): List<Npc> {
        if (toMinutes <= fromMinutes) return npcs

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

        var current = npcs
        var previousSlot = timeSlot(fromMinutes)
        var minute = fromMinutes + 1
        while (minute <= toMinutes) {
            val slot = timeSlot(minute)
            if (minute % 30L == 0L || slot != previousSlot) {
                current = advanceOneStep(current, byId, actions, slot)
            }
            previousSlot = slot
            minute++
        }
        return current
    }

    private fun timeSlot(minutes: Long): String {
        val hour = ((minutes / 60) % 24).toInt()
        return when (hour) {
            in 6..11 -> "morning"
            in 12..17 -> "afternoon"
            else -> "evening"
        }
    }

    private fun advanceOneStep(
        npcs: List<Npc>,
        locations: Map<String, Location>,
        actions: List<NpcPlanAction>,
        timeSlot: String
    ): List<Npc> = npcs.map { npc ->
        if (npc.status == "dead" || npc.status == "unconscious") {
            npc.copy(currentGoalId = null, planActionIds = emptyList())
        } else {
            val destination = npc.schedule[timeSlot]
                ?.takeIf { locations.containsKey(it) }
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
                ?.takeIf { locations.containsKey(it) }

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
