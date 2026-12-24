import { useCallback, useState } from "react";

export interface Action {
  busy: boolean;
  error: string | null;
  /** Runs `work` and resolves to whether it succeeded. */
  run: (work: () => Promise<void>) => Promise<boolean>;
  clearError: () => void;
}

/** One request a person starts: its busy flag, and the failure in words. */
export function useAction(explain: (error: unknown) => string): Action {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const run = async (work: () => Promise<void>) => {
    setBusy(true);
    setError(null);
    try {
      await work();
      return true;
    } catch (failure) {
      setError(explain(failure));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const clearError = useCallback(() => setError(null), []);
  return { busy, error, run, clearError };
}
