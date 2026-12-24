// frontend/src/editor/core/services/httpErrorHandler.ts
import { alert } from "@editor/components/toast";
import {
  broadcastErroredFiles,
  extractErrorFileIds,
  normalizeAxiosErrorData,
} from "@editor/services/errorUtils";
import { showSpecialErrorToast } from "@editor/services/specialErrorToasts";
import axios from "axios";
import {
  clampText,
  extractAxiosErrorMessage,
} from "@editor/services/httpErrorUtils";
import { stripBasePath, withBasePath } from "@editor/constants/app";

// Module-scoped state to reduce global variable usage
const recentSpecialByEndpoint: Record<string, number> = {};
const SPECIAL_SUPPRESS_MS = 1500; // brief window to suppress generic duplicate after special toast

// Loop breaker: a second 401 redirect within this window means the login page
// bounced us back with a live session — redirecting again would loop forever.
const LOGIN_REDIRECT_THROTTLE_KEY = "stirling_last_401_redirect";
const LOGIN_REDIRECT_THROTTLE_MS = 10_000;

function loginRedirectRecentlyFired(): boolean {
  try {
    const last = Number(
      window.sessionStorage.getItem(LOGIN_REDIRECT_THROTTLE_KEY),
    );
    return (
      Number.isFinite(last) && Date.now() - last < LOGIN_REDIRECT_THROTTLE_MS
    );
  } catch {
    return false;
  }
}

function markLoginRedirectFired(): void {
  try {
    window.sessionStorage.setItem(
      LOGIN_REDIRECT_THROTTLE_KEY,
      String(Date.now()),
    );
  } catch {
    // sessionStorage unavailable — fail open
  }
}

/**
 * Handles HTTP errors with toast notifications and file error broadcasting
 * Returns true if the error should be suppressed (deduplicated), false otherwise
 */
export async function handleHttpError(error: unknown): Promise<boolean> {
  // A request the caller aborted (a cancelled run) is not a failure to report.
  // Its signal is checked as well as axios's own cancel type: an abort can also
  // surface as a network error.
  const signal = (error as { config?: { signal?: AbortSignal } } | null)?.config
    ?.signal;
  if (axios.isCancel(error) || signal?.aborted) return false;
  const axiosError = axios.isAxiosError(error) ? error : undefined;
  const skipAuthRedirect = axiosError?.config?.skipAuthRedirect === true;
  // Check if this error should skip the global toast (component will handle it)
  if (axiosError?.config?.suppressErrorToast === true) {
    return false; // Don't show global toast, but continue rejection
  }

  // Handle 401 authentication errors
  const status: number | undefined = axiosError?.response?.status;
  if (status === 401) {
    const pathname = window.location.pathname;

    // Check if we're already on an auth page
    const isAuthPage =
      pathname.includes("/login") ||
      pathname.includes("/signup") ||
      pathname.includes("/auth/") ||
      pathname.includes("/invite/");

    const isPublicMobilePage =
      pathname.includes("/mobile-scanner") || pathname.includes("/mobile-sign");

    if (!isAuthPage && !isPublicMobilePage && !skipAuthRedirect) {
      if (loginRedirectRecentlyFired()) {
        console.warn(
          "[httpErrorHandler] 401 redirect already fired moments ago — suppressing repeat to avoid a login loop:",
          axiosError?.config?.url,
        );
        return true;
      }
      console.debug("[httpErrorHandler] 401 detected, redirecting to login");
      // Router-relative, not browser-relative: the sign-in gate replays this
      // through navigate(), which re-applies the basename. Keeping the base
      // path here yields /app/app/<tool> on a subpath deploy.
      const currentLocation =
        stripBasePath(window.location.pathname) + window.location.search;
      markLoginRedirectFired();
      window.location.href = `${withBasePath("/login")}?from=${encodeURIComponent(currentLocation)}`;
      return true; // Suppress toast since we're redirecting
    }

    // On auth pages, suppress the toast (user is already trying to authenticate)
    console.debug("[httpErrorHandler] Suppressing 401 on auth page:", pathname);
    return true;
  }

  // Normalize response data ONCE, reuse for the message, ID extraction and special toasts
  const raw = axiosError?.response?.data;
  let normalized: unknown = raw;
  try {
    normalized = await normalizeAxiosErrorData(raw);
  } catch (e) {
    console.debug("normalizeAxiosErrorData", e);
  }

  // Tool calls ask for blobs, so read the message from the normalized body, not the raw blob.
  const { title, body } = extractAxiosErrorMessage(
    axiosError?.response
      ? {
          ...axiosError,
          response: { ...axiosError.response, data: normalized },
        }
      : error,
  );

  // 1) If server sends structured file IDs for failures, also mark them errored in UI
  try {
    const ids = extractErrorFileIds(normalized);
    if (ids && ids.length > 0) {
      broadcastErroredFiles(ids);
    }
  } catch (e) {
    console.debug("extractErrorFileIds", e);
  }

  // 2) Generic-vs-special dedupe by endpoint
  const url: string | undefined = axiosError?.config?.url;
  const now = Date.now();
  const isSpecial =
    status === 422 ||
    status === 409 || // often actionable conflicts
    /Failed files:/.test(body) ||
    /invalid\/corrupted file\(s\)/i.test(body);

  if (isSpecial && url) {
    recentSpecialByEndpoint[url] = now;
  }
  if (!isSpecial && url) {
    const last = recentSpecialByEndpoint[url] || 0;
    if (now - last < SPECIAL_SUPPRESS_MS) {
      return true; // Suppress this error (deduplicated)
    }
  }

  // 3) Show specialized friendly toasts if matched; otherwise show the generic one
  let rawString: string | undefined;
  try {
    rawString =
      typeof normalized === "string" ? normalized : JSON.stringify(normalized);
  } catch (e) {
    console.debug("extractErrorFileIds", e);
  }

  const handled = showSpecialErrorToast(rawString, { status });
  if (!handled) {
    const displayBody = clampText(body);
    alert({
      alertType: "error",
      title,
      body: displayBody,
      expandable: true,
      isPersistentPopup: false,
    });
  }

  return false; // Error was handled with toast, continue normal rejection
}
