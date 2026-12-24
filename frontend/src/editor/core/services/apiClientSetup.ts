import type { AxiosInstance, InternalAxiosRequestConfig } from "axios";
import { getBrowserId } from "@editor/utils/browserIdentifier";
import { isOwnBackend } from "@editor/accounts/session/backendUrl";
import { reportUnauthorized } from "@editor/accounts/session/unauthorized";
import {
  changesState,
  readXsrfToken,
  XSRF_HEADER,
} from "@editor/accounts/session/xsrf";

export function setupApiInterceptors(client: AxiosInstance): void {
  // Add browser ID header for WAU tracking
  client.interceptors.request.use(
    (config) => {
      const browserId = getBrowserId();
      config.headers["X-Browser-Id"] = browserId;
      return config;
    },
    (error) => Promise.reject(error),
  );

  client.interceptors.request.use((config) => {
    if (!changesState(config.method)) return config;
    const token = readXsrfToken();
    if (token && isOwnBackend(client.getUri(config))) {
      config.headers[XSRF_HEADER] = token;
    }
    return config;
  });

  // Must be registered before the error handler, which would otherwise leave the page for /login
  // and lose the place the user was in. The account gate shows sign-in over the same URL instead.
  client.interceptors.response.use(undefined, (error) => {
    const { config, response } = error as {
      config?: InternalAxiosRequestConfig;
      response?: { status?: number };
    };
    if (
      config &&
      response?.status === 401 &&
      isOwnBackend(client.getUri(config)) &&
      reportUnauthorized()
    ) {
      config.skipAuthRedirect = true;
    }
    return Promise.reject(error);
  });
}

/** Headers a raw fetch() to this app's backend needs, beside sending its cookies. */
export async function getAuthHeaders(): Promise<Record<string, string>> {
  const token = readXsrfToken();
  return token ? { [XSRF_HEADER]: token } : {};
}
