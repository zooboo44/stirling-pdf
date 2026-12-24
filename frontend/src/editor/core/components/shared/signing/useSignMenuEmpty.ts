import type { QuickNavEntryId } from "@editor/contexts/QuickNavHostContext";

const NO_HIDDEN: QuickNavEntryId[] = [];

/**
 * True when the hide-unavailable-tools setting leaves the Sign menu nothing to
 * offer, so its trigger should go too. Must match what SignMenu renders.
 */
export function useSignMenuEmpty(hidden: QuickNavEntryId[] = NO_HIDDEN) {
  return (
    hidden.includes("sign") &&
    hidden.includes("certSign") &&
    hidden.includes("sharedSign")
  );
}
