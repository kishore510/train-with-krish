package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.ai.AiException
import dev.krishnabuilds.fitness.ai.InvalidPlanException
import dev.krishnabuilds.fitness.ai.NutritionistAi
import dev.krishnabuilds.fitness.ai.SwapHint
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.domain.nutritionist.Budget
import dev.krishnabuilds.fitness.domain.nutritionist.Dish
import dev.krishnabuilds.fitness.domain.nutritionist.ImportGoals
import dev.krishnabuilds.fitness.domain.nutritionist.ImportItem
import dev.krishnabuilds.fitness.domain.nutritionist.NutriRules
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSection
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** One section before and after the AI's change. */
data class SectionChange(val section: PlanSection, val before: List<Ingredient>, val after: List<Ingredient>) {
    val beforeBudget: Budget get() = Budget.of(before)
    val afterBudget: Budget get() = Budget.of(after)
}

/** Something the AI made that the person hasn't saved yet. Nothing is written until they accept it. */
sealed interface NutriProposal {
    val profileId: Long

    /** A swapped section ([swapped] set) or a one-off change to a day. */
    data class Sections(
        override val profileId: Long,
        val day: LocalDate,
        val label: String,
        val changes: List<SectionChange>,
        val swapped: PlanSection? = null,
        val answer: List<NutriSection> = emptyList(),
    ) : NutriProposal

    data class Dishes(
        override val profileId: Long,
        val day: LocalDate,
        val dishes: List<Dish>,
        val askedWith: Map<PlanSection, List<Ingredient>>,
    ) : NutriProposal

    data class Import(override val profileId: Long, val lines: List<ImportLine>, val goals: ImportGoals) : NutriProposal
}

/** One line read from a pasted plan; lines with a forbidden food start unticked. */
data class ImportLine(val section: PlanSection, val item: ImportItem, val warnings: List<String>, val forbidden: Boolean)

enum class NutriTask(val working: String) {
    SWAP("Finding a swap that keeps your plan's numbers…"),
    DAY("Changing today's plan as you asked…"),
    DISHES("Turning your plan into dishes and recipes…"),
    IMPORT("Reading your plan…"),
}

/** Whose request this is; null when idle. */
val NutriAiState.profileId: Long?
    get() = when (this) {
        NutriAiState.Idle -> null
        is NutriAiState.Working -> profileId
        is NutriAiState.Ready -> proposal.profileId
        is NutriAiState.Failed -> profileId
    }

sealed interface NutriAiState {
    data object Idle : NutriAiState
    data class Working(val profileId: Long, val task: NutriTask, val mealId: Long? = null) : NutriAiState
    data class Ready(val proposal: NutriProposal) : NutriAiState
    data class Failed(val profileId: Long, val task: NutriTask, val message: String) : NutriAiState
}

/**
 * Runs AI requests on a nutritionist's plan outside any one screen, so they finish
 * if you move on, and holds the result as a [NutriProposal] until you save or
 * discard it. Only one runs at a time.
 */
@Singleton
class NutritionistAiService @Inject constructor(
    private val repo: NutritionistPlanRepository,
    private val profiles: ProfileRepository,
    private val ai: NutritionistAi,
    private val clock: Clock,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    private val _state = MutableStateFlow<NutriAiState>(NutriAiState.Idle)
    val state: StateFlow<NutriAiState> = _state

    val busy: Boolean get() = _state.value is NutriAiState.Working

    fun swapSection(meal: MealEntity, hint: SwapHint?, fridge: String) {
        val section = meal.section ?: return
        start(meal.profileId, NutriTask.SWAP, meal.id) {
            val rows = repo.day(meal.profileId, meal.day)
            val plan = rows.associate { it.section!! to it.ingredients }
            val result = ai.swapSection(input(meal.profileId), meal.day, plan, section, hint, fridge)
            val label = hint?.label ?: if (fridge.isNotBlank()) "From what's in the fridge" else "Swapped"
            NutriProposal.Sections(
                meal.profileId, meal.day, label,
                listOf(SectionChange(section, plan.getValue(section), result.items.map { it.toIngredient() })),
                swapped = section, answer = listOf(result),
            )
        }
    }

    fun adjustDay(profileId: Long, day: LocalDate, request: String) {
        if (request.isBlank()) return
        start(profileId, NutriTask.DAY) {
            val plan = repo.day(profileId, day).associate { it.section!! to it.ingredients }
            check(plan.isNotEmpty()) { "That day has nothing planned." }
            val result = ai.adjustDay(input(profileId), day, plan, request)
            val changes = result.mapNotNull { s ->
                val before = plan[s.section] ?: return@mapNotNull null
                val after = s.items.map { it.toIngredient() }
                if (before.map { it.displayName to it.quantity } == after.map { it.name to it.quantity }) null else SectionChange(s.section, before, after)
            }
            check(changes.isNotEmpty()) { "The AI kept the day as it was. Try saying more about what you'd like." }
            NutriProposal.Sections(profileId, day, request.trim(), changes, answer = result)
        }
    }

    /** Dishes for every section of [day], or just [only]. */
    fun makeDishes(profileId: Long, day: LocalDate, only: PlanSection? = null, mealId: Long? = null) {
        start(profileId, NutriTask.DISHES, mealId) {
            val plan = repo.day(profileId, day).filter { only == null || it.section == only }.associate { it.section!! to it.ingredients }
            check(plan.isNotEmpty()) { "That day has nothing planned." }
            NutriProposal.Dishes(profileId, day, ai.dishes(input(profileId), day, plan), plan)
        }
    }

    fun readPlan(profileId: Long, text: String) {
        if (text.isBlank()) return
        start(profileId, NutriTask.IMPORT) {
            val answer = ai.readPlan(input(profileId), text)
            val checker = input(profileId).rules.checker
            val lines = answer.sections.sortedBy { it.section.ordinal }.flatMap { s ->
                s.items.map { item ->
                    val forbidden = (listOf(item.name) + item.options).any { checker.check(it, "item").isNotEmpty() }
                    ImportLine(s.section, item, NutriRules.importWarnings(item, checker), forbidden)
                }
            }
            NutriProposal.Import(profileId, lines, answer.goals)
        }
    }

    /** Saves a Sections proposal: for that day only, or (a swap) into the plan for every day. */
    fun acceptSections(everyDay: Boolean) = accept<NutriProposal.Sections> { p ->
        val swapped = p.swapped
        if (everyDay && swapped != null) {
            repo.replaceSectionInPlan(p.profileId, swapped, p.answer.single { it.section == swapped }.items)
        } else {
            repo.applyForDay(p.profileId, p.day, p.answer.filter { s -> p.changes.any { it.section == s.section } }, p.label)
        }
    }

    /** Saves whatever swap, day change or dishes is waiting. */
    fun acceptSectionsOrDishes(everyDay: Boolean) = when ((_state.value as? NutriAiState.Ready)?.proposal) {
        is NutriProposal.Sections -> acceptSections(everyDay)
        is NutriProposal.Dishes -> acceptDishes()
        else -> Unit
    }

    fun acceptDishes() = accept<NutriProposal.Dishes> { p -> repo.saveDishes(p.profileId, p.day, p.dishes, p.askedWith) }

    /** [picked] are indexes into the proposal's lines. */
    fun acceptImport(picked: Set<Int>, replace: Boolean, useGoals: Boolean) = accept<NutriProposal.Import> { p ->
        val lines = p.lines.filterIndexed { i, _ -> i in picked }.map { it.section to it.item }
        repo.importItems(p.profileId, lines, p.goals.takeIf { useGoals }, replace)
    }

    fun dismiss() {
        if (_state.value !is NutriAiState.Working) _state.value = NutriAiState.Idle
    }

    fun cancel() {
        job?.cancel()
        _state.value = NutriAiState.Idle
    }

    private suspend fun input(profileId: Long) =
        (profiles.get(profileId) ?: error("That profile is gone")).mealPlanInput(LocalDate.now(clock))

    private inline fun <reified P : NutriProposal> accept(crossinline save: suspend (P) -> Unit) {
        val p = (_state.value as? NutriAiState.Ready)?.proposal as? P ?: return
        _state.value = NutriAiState.Idle
        scope.launch { save(p) }
    }

    private fun start(profileId: Long, task: NutriTask, mealId: Long? = null, block: suspend () -> NutriProposal) {
        if (busy) return
        _state.value = NutriAiState.Working(profileId, task, mealId)
        job = scope.launch {
            _state.value = try {
                NutriAiState.Ready(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiException) {
                NutriAiState.Failed(profileId, task, e.message ?: "That didn't work")
            } catch (e: InvalidPlanException) {
                NutriAiState.Failed(profileId, task, "Couldn't get an answer that keeps your plan's numbers and rules after three tries. " + (e.violations.firstOrNull()?.toString() ?: ""))
            } catch (e: IllegalStateException) {
                NutriAiState.Failed(profileId, task, e.message ?: "That didn't work")
            }
        }
    }
}
