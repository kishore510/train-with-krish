// The JSON Schemas live once, in the app's assets, and are bundled into the Worker
// at deploy time. The app validates every answer again in code.
import mealPlanFile from "../../app/src/main/assets/schemas/meal_plan.v1.json";
import nutritionistDishesFile from "../../app/src/main/assets/schemas/nutritionist_dishes.v1.json";
import nutritionistImportFile from "../../app/src/main/assets/schemas/nutritionist_import.v1.json";
import nutritionistSectionsFile from "../../app/src/main/assets/schemas/nutritionist_sections.v1.json";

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
