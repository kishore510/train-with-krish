// The JSON Schemas live once, in the app's assets, and are bundled into the Worker
// at deploy time. The app validates every answer again in code.
import mealPlanFile from "../../app/src/main/assets/schemas/meal_plan.v1.json";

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
