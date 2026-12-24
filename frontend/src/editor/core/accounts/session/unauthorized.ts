type Listener = () => void;

const listeners = new Set<Listener>();

/**
 * Carries "a request came back 401" from the axios interceptor, which is outside React, to the
 * session provider. Returns false when nothing is listening, so the caller can fall back.
 */
export function reportUnauthorized(): boolean {
  for (const listener of listeners) listener();
  return listeners.size > 0;
}

export function onUnauthorized(listener: Listener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
