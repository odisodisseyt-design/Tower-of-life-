package com.toweroflife.game

import org.junit.Assert.*
import org.junit.Test

class NpcPlannerTest {
    @Test fun buildsMultiStepPlanFromCurrentFacts() {
        val plan = NpcPlanner.choosePlan(
            facts = mapOf("location" to "street", "has_food" to "false"),
            goals = listOf(NpcGoal("eat", 10, listOf(NpcCondition("has_food", "true")))),
            actions = listOf(
                NpcPlanAction(
                    "go_to_market",
                    listOf(NpcCondition("location", "street")),
                    listOf(NpcEffect("location", "market")),
                    cost = 1
                ),
                NpcPlanAction(
                    "buy_food",
                    listOf(NpcCondition("location", "market"), NpcCondition("has_food", "false")),
                    listOf(NpcEffect("has_food", "true")),
                    cost = 2
                )
            )
        )

        assertNotNull(plan)
        assertEquals("eat", plan!!.goalId)
        assertEquals(listOf("go_to_market", "buy_food"), plan.actions.map { it.id })
        assertEquals(3, plan.cost)
    }

    @Test fun doesNotInventAPlanWhenGoalIsUnreachable() {
        val plan = NpcPlanner.choosePlan(
            facts = mapOf("location" to "street"),
            goals = listOf(NpcGoal("fly", 100, listOf(NpcCondition("can_fly", "true")))),
            actions = emptyList()
        )

        assertNull(plan)
    }

    @Test fun actionCannotRunWhenItsPreconditionsAreNotMet() {
        val plan = NpcPlanner.choosePlan(
            facts = mapOf("location" to "street", "has_money" to "false"),
            goals = listOf(NpcGoal("buy", 10, listOf(NpcCondition("has_food", "true")))),
            actions = listOf(
                NpcPlanAction(
                    "buy_food",
                    listOf(NpcCondition("location", "market"), NpcCondition("has_money", "true")),
                    listOf(NpcEffect("has_food", "true"))
                )
            )
        )

        assertNull(plan)
    }

    @Test fun higherPriorityReachableGoalWinsOverCheaperLowPriorityGoal() {
        val plan = NpcPlanner.choosePlan(
            facts = mapOf("at_home" to "false", "has_food" to "false"),
            goals = listOf(
                NpcGoal("return_home", 2, listOf(NpcCondition("at_home", "true"))),
                NpcGoal("find_food", 8, listOf(NpcCondition("has_food", "true")))
            ),
            actions = listOf(
                NpcPlanAction("walk_home", emptyList(), listOf(NpcEffect("at_home", "true")), 1),
                NpcPlanAction("get_food", emptyList(), listOf(NpcEffect("has_food", "true")), 5)
            )
        )

        assertNotNull(plan)
        assertEquals("find_food", plan!!.goalId)
    }

    @Test fun equalInputsProduceTheSamePlan() {
        val facts = mapOf("location" to "street")
        val goals = listOf(NpcGoal("reach_market", 5, listOf(NpcCondition("location", "market"))))
        val actions = listOf(
            NpcPlanAction("z_route", listOf(NpcCondition("location", "street")), listOf(NpcEffect("location", "market")), 1),
            NpcPlanAction("a_route", listOf(NpcCondition("location", "street")), listOf(NpcEffect("location", "market")), 1)
        )

        val first = NpcPlanner.choosePlan(facts, goals, actions)
        val second = NpcPlanner.choosePlan(facts, goals, actions)

        assertEquals(first, second)
        assertEquals("a_route", first!!.actions.single().id)
    }

    @Test fun supportsNegativeConditionsAndRemovingFacts() {
        val plan = NpcPlanner.choosePlan(
            facts = mapOf("has_job" to "true", "at_work" to "false", "shift_active" to "true"),
            goals = listOf(NpcGoal("off_duty", 4, listOf(NpcCondition("at_work", "false"), NpcCondition("shift_active", "true", negated = true)))),
            actions = listOf(
                NpcPlanAction(
                    "finish_shift",
                    listOf(NpcCondition("has_job", "true"), NpcCondition("at_work", "false")),
                    listOf(NpcEffect("shift_active", remove = true))
                )
            )
        )

        assertNotNull(plan)
        assertEquals("finish_shift", plan!!.actions.single().id)
    }
}
