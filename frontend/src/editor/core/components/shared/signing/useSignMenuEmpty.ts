import type { ToolId } from "@editor/types/toolId";

const NO_HIDDEN: ToolId[] = [];

/**
 * True when the hide-unavailable-tools setting leaves the Sign menu nothing to
 * offer, so its trigger should go too. Must match what SignMenu renders.
 */
export function useSignMenuEmpty(hidden: ToolId[] = NO_HIDDEN) {
  return hidden.includes("sign") && hidden.includes("certSign");
}
