// The JSON Schemas live once, in the app's assets, and are bundled into the Worker
// at deploy time. The app validates every answer again in code.
import checkInFile from "../../app/src/main/assets/schemas/checkin.v1.json";
import exercisesFile from "../../app/src/main/assets/exercises.json";
import mealPlanFile from "../../app/src/main/assets/schemas/meal_plan.v1.json";
import nutritionistDishesFile from "../../app/src/main/assets/schemas/nutritionist_dishes.v1.json";
import nutritionistImportFile from "../../app/src/main/assets/schemas/nutritionist_import.v1.json";
import nutritionistSectionsFile from "../../app/src/main/assets/schemas/nutritionist_sections.v1.json";
import workoutPlanFile from "../../app/src/main/assets/schemas/workout_plan.v1.json";

type Schema = Record<string, unknown>;

/** Drops annotation keys structured outputs doesn't need. */
export function forModel(schema: Schema): Schema {
  const { $schema: _s, $id: _i, title: _t, ...rest } = schema;
  return rest;
}

const mealPlan = mealPlanFile as unknown as Schema & { $defs: Record<string, Schema> };

export const MEAL_PLAN_SCHEMA: Schema = forModel(mealPlan);

/** One meal, for "swap this lunch": the plan's meal definition as the root. */
export const MEAL_ITEM_SCHEMA: Schema = { ...mealPlan.$defs.meal };

/** A nutritionist's plan, changed on request: a swapped section or a one-off day. */
export const NUTRITIONIST_SECTIONS_SCHEMA: Schema = forModel(nutritionistSectionsFile as unknown as Schema);

/** A day's nutritionist items made into dishes with recipes. */
export const NUTRITIONIST_DISHES_SCHEMA: Schema = forModel(nutritionistDishesFile as unknown as Schema);

/** A pasted nutritionist plan read into sections and items. */
export const NUTRITIONIST_IMPORT_SCHEMA: Schema = forModel(nutritionistImportFile as unknown as Schema);

// ── Workouts ──

/** Every id in the bundled library. Constraining exerciseId to these means the model
 *  can't invent a move; the app still checks equipment, kinds and limits itself. */
export const EXERCISE_IDS: string[] = (exercisesFile as unknown as { id: string }[]).map((e) => e.id);

const workoutPlan = workoutPlanFile as unknown as Schema & { $defs: Record<string, Schema & { properties: Record<string, Schema> }> };
const item = workoutPlan.$defs.item!;
const workoutDefs: Record<string, Schema> = {
  ...workoutPlan.$defs,
  item: { ...item, properties: { ...item.properties, exerciseId: { type: "string", enum: EXERCISE_IDS } } },
};

/** A week of workouts. */
export const WORKOUT_PLAN_SCHEMA: Schema = { ...forModel(workoutPlan), $defs: workoutDefs };

/** One session, for "swap this session": the session definition as the root, with its item definition. */
export const WORKOUT_ITEM_SCHEMA: Schema = { ...workoutDefs.session!, $defs: { item: workoutDefs.item! } };

// ── Weekly check-in ──

/** The write-up around a check-in the app's rules already decided: words only, no numbers to set. */
export const CHECK_IN_SCHEMA: Schema = forModel(checkInFile as unknown as Schema);
