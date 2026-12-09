package com.toweroflife.game

/**
 * Shared, deterministic simulation for every living NPC.
 *
 * Schedules are low-priority goals. Basic needs can temporarily override them.
 * Locations advertise services; the planner routes NPCs through real exits and
 * only applies a service when its location preconditions are met.
 */
object NpcSimulation {
    private val serviceByNeed = mapOf(
        "hunger" to "food",
        "thirst" to "water",
        "fatigue" to "rest",
        "safety" to "shelter",
        "social" to "social"
    )

    fun advance(
        npcs: List<Npc>,
        locations: List<Location>,
        fromMinutes: Long,
        toMinutes: Long
    ): List<Npc> {
        if (toMinutes <= fromMinutes) return npcs

        val byId = locations.associateBy { it.id }
        val actions = buildActions(locations)
        var current = npcs
        var nextTick = (fromMinutes / 30L + 1L) * 30L
        while (nextTick <= toMinutes) {
            current = advanceOneStep(current, byId, actions, timeSlot(nextTick))
            nextTick += 30L
        }
        return current
    }

    private fun buildActions(locations: List<Location>): List<NpcPlanAction> {
        val movement = locations.flatMap { location ->
            location.exits
                .filter { destination -> locations.any { it.id == destination } }
                .distinct()
                .map { destination ->
                    NpcPlanAction(
                        id = "move:${location.id}->${destination}",
                        preconditions = listOf(NpcCondition("location", location.id)),
                        effects = listOf(NpcEffect("location", destination)),
                        cost = 1
                    )
                }
        }
        val services = locations.flatMap { location ->
            serviceByNeed.mapNotNull { (need, service) ->
                if (service !in location.services) return@mapNotNull null
                val preconditions = mutableListOf(NpcCondition("location", location.id))
                if (need == "social") preconditions += NpcCondition("company_at_${location.id}", "true")
                NpcPlanAction(
                    id = "service:${need}:${location.id}",
                    preconditions = preconditions,
                    effects = listOf(NpcEffect("need_${need}", "low")),
                    cost = 1
                )
            }
        }
        return (movement + services).sortedBy { it.id }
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
            val location = locations[npc.locationId]
            val company = npcs.any { other ->
                other.id != npc.id &&
                    other.status != "dead" &&
                    other.status != "unconscious" &&
                    other.locationId == npc.locationId
            }
            val updated = npc.copy(needs = advanceNeeds(npc.needs, location, company))
            val facts = buildFacts(updated, npcs)
            val goals = buildGoals(updated, timeSlot, locations)
            val selected = NpcPlanner.choosePlan(facts, goals, actions)
                ?: return@map updated.copy(currentGoalId = null, planActionIds = emptyList())

            val savedAction = if (npc.currentGoalId == selected.goalId) {
                npc.planActionIds.firstOrNull()
                    ?.let { id -> actions.firstOrNull { it.id == id } }
                    ?.takeIf { action -> isApplicable(action, facts) }
            } else null
            val action = savedAction ?: selected.actions.firstOrNull()
            val remaining = when {
                savedAction != null -> npc.planActionIds.drop(1)
                action != null -> selected.actions.drop(1).map { it.id }
                else -> emptyList()
            }

            val nextLocation = action?.takeIf { it.id.startsWith("move:") }
                ?.effects?.firstOrNull { it.key == "location" }
                ?.value?.takeIf { locations.containsKey(it) }
            val nextNeeds = action?.takeIf { it.id.startsWith("service:") }
                ?.let { applyService(updated.needs, it.id) }
                ?: updated.needs

            updated.copy(
                locationId = nextLocation ?: updated.locationId,
                needs = nextNeeds,
                currentGoalId = selected.goalId,
                planActionIds = remaining
            )
        }
    }

    private fun buildFacts(npc: Npc, npcs: List<Npc>): Map<String, String> {
        val facts = mutableMapOf(
            "location" to npc.locationId,
            "need_hunger" to needBand(npc.needs.hunger),
            "need_thirst" to needBand(npc.needs.thirst),
            "need_fatigue" to needBand(npc.needs.fatigue),
            "need_safety" to needBand(npc.needs.safety),
            "need_social" to needBand(npc.needs.social)
        )
        npcs.asSequence()
            .filter { it.id != npc.id && it.status != "dead" && it.status != "unconscious" }
            .map { it.locationId }
            .distinct()
            .forEach { locationId -> facts["company_at_${locationId}"] = "true" }
        return facts
    }

    private fun buildGoals(
        npc: Npc,
        timeSlot: String,
        locations: Map<String, Location>
    ): List<NpcGoal> = buildList {
        npc.schedule[timeSlot]
            ?.takeIf { locations.containsKey(it) }
            ?.let { destination ->
                add(NpcGoal("schedule:${destination}", 10, listOf(NpcCondition("location", destination))))
            }

        val needs = npc.needs
        if (needs.hunger >= 60) add(NpcGoal("need:hunger", 40 + needs.hunger / 5, listOf(NpcCondition("need_hunger", "low"))))
        if (needs.thirst >= 55) add(NpcGoal("need:thirst", 45 + needs.thirst / 4, listOf(NpcCondition("need_thirst", "low"))))
        if (needs.fatigue >= 70) add(NpcGoal("need:fatigue", 35 + needs.fatigue / 5, listOf(NpcCondition("need_fatigue", "low"))))
        if (needs.safety >= 35) add(NpcGoal("need:safety", 60 + needs.safety / 3, listOf(NpcCondition("need_safety", "low"))))
        if (needs.social >= 75) add(NpcGoal("need:social", 20 + needs.social / 5, listOf(NpcCondition("need_social", "low"))))
    }

    private fun advanceNeeds(needs: NpcNeeds, location: Location?, hasCompany: Boolean): NpcNeeds {
        val sheltered = location?.services?.contains("shelter") == true
        val safetyDelta = when {
            sheltered -> -5
            (location?.danger ?: 0) > 0 -> (location?.danger ?: 0) * 2
            else -> -1
        }
        val socialDelta = if (hasCompany && location?.services?.contains("social") == true) -5 else 1
        return NpcNeeds(
            hunger = (needs.hunger + 1).coerceIn(0, 100),
            thirst = (needs.thirst + 2).coerceIn(0, 100),
            fatigue = (needs.fatigue + 1).coerceIn(0, 100),
            safety = (needs.safety + safetyDelta).coerceIn(0, 100),
            social = (needs.social + socialDelta).coerceIn(0, 100)
        )
    }

    private fun applyService(needs: NpcNeeds, actionId: String): NpcNeeds {
        val need = actionId.split(':').getOrNull(1)
        return when (need) {
            "hunger" -> needs.copy(hunger = 25)
            "thirst" -> needs.copy(thirst = 20)
            "fatigue" -> needs.copy(fatigue = 15)
            "safety" -> needs.copy(safety = 10)
            "social" -> needs.copy(social = 20)
            else -> needs
        }
    }

    private fun needBand(value: Int): String = when {
        value >= 70 -> "critical"
        value >= 35 -> "elevated"
        else -> "low"
    }

    private fun isApplicable(action: NpcPlanAction, facts: Map<String, String>): Boolean =
        action.preconditions.all { condition ->
            val matches = facts[condition.key] == condition.value
            if (condition.negated) !matches else matches
        }
}
