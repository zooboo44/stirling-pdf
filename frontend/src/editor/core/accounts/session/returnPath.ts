import { stripBasePath } from "@editor/constants/app";

const STORAGE_KEY = "accounts.returnPath";

/** The route that only ever shows sign-in, used by sign-out and by provider errors. */
export const SIGN_IN_ROUTE = "/login";

const NEVER_RETURN_TO = [SIGN_IN_ROUTE, "/oauth2", "/api"];

export function isSignInRoute(pathname: string): boolean {
  return pathname === SIGN_IN_ROUTE || pathname.startsWith(`${SIGN_IN_ROUTE}/`);
}

/**
 * A router path (without the context path) that is safe to open after sign-in, or null.
 *
 * Resolved with the browser's own URL parser rather than by inspecting the text: it drops tabs
 * and newlines and reads a backslash as a slash, so "/\t/evil.example" is another site.
 */
export function safeReturnPath(raw: string | null | undefined): string | null {
  if (!raw || !raw.startsWith("/")) return null;
  let url: URL;
  try {
    url = new URL(raw, window.location.origin);
  } catch {
    return null;
  }
  if (url.origin !== window.location.origin) return null;
  const pathname = stripBasePath(url.pathname);
  if (pathname.startsWith("//")) return null;
  const blocked = NEVER_RETURN_TO.some(
    (route) => pathname === route || pathname.startsWith(`${route}/`),
  );
  return blocked ? null : `${pathname}${url.search}${url.hash}`;
}

/** Keeps the page to come back to while the browser is away at a sign-in provider. */
export function rememberReturnPath(path: string): void {
  const safe = safeReturnPath(path);
  try {
    if (safe) window.sessionStorage.setItem(STORAGE_KEY, safe);
    else window.sessionStorage.removeItem(STORAGE_KEY);
  } catch {
    // Storage is unavailable in some private modes; sign-in then lands on the start page.
  }
}

export function rememberedReturnPath(): string | null {
  try {
    return safeReturnPath(window.sessionStorage.getItem(STORAGE_KEY));
  } catch {
    return null;
  }
}

export function forgetReturnPath(): void {
  try {
    window.sessionStorage.removeItem(STORAGE_KEY);
  } catch {
    // Nothing was stored if storage is unavailable.
  }
}
