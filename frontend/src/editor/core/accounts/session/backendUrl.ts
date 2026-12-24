import { getApiBaseUrl } from "@editor/services/apiClientConfig";

/** A full address on this app's backend, including the context path it is served under. */
export function backendUrl(path: string): string {
  return `${getApiBaseUrl().replace(/\/+$/, "")}${path}`;
}

/** Whether `url` is on this app's backend. False for another server the client was pointed at. */
export function isOwnBackend(url: string): boolean {
  if (typeof window === "undefined") return false;
  try {
    const page = window.location.href;
    return new URL(url, page).origin === new URL(getApiBaseUrl(), page).origin;
  } catch {
    return false;
  }
}
