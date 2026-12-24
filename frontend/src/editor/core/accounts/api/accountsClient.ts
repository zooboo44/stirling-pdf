import type { AxiosRequestConfig } from "axios";
import apiClient from "@editor/services/apiClient";
import type {
  Account,
  AccountChanges,
  AccountsStatus,
  ApiKey,
  AuditFilters,
  AuditPage,
  CreatedApiKey,
  NewAccount,
  NewApiKey,
  ProfileChanges,
  SetupRequest,
} from "@editor/accounts/api/types";
import { httpStatus } from "@editor/accounts/api/errors";

const ROOT = "/api/v1/accounts";

/** The accounts screens show their own errors, so the global toast stays quiet. */
const INLINE_ERRORS: AxiosRequestConfig = {
  suppressErrorToast: true,
  skipAuthRedirect: true,
};

const segment = encodeURIComponent;

function auditParams(filters: AuditFilters): Record<string, string> {
  const params: Record<string, string> = {};
  for (const [name, value] of Object.entries(filters)) {
    if (typeof value === "string" && value.trim() !== "") {
      params[name] = value.trim();
    }
  }
  return params;
}

export const accountsClient = {
  async status(): Promise<AccountsStatus> {
    const { data } = await apiClient.get<AccountsStatus>(
      `${ROOT}/status`,
      INLINE_ERRORS,
    );
    return data;
  },

  async setUp(request: SetupRequest): Promise<void> {
    await apiClient.post(`${ROOT}/setup`, request, INLINE_ERRORS);
  },

  async signIn(username: string, password: string): Promise<void> {
    await apiClient.post(
      `${ROOT}/session`,
      { username, password },
      INLINE_ERRORS,
    );
  },

  /** A session that has already ended counts as signed out. */
  async signOut(): Promise<void> {
    try {
      await apiClient.delete(`${ROOT}/session`, INLINE_ERRORS);
    } catch (error) {
      if (httpStatus(error) !== 401) throw error;
    }
  },

  /** Null when nobody is signed in. */
  async currentAccount(): Promise<Account | null> {
    try {
      const { data } = await apiClient.get<Account>(
        `${ROOT}/me`,
        INLINE_ERRORS,
      );
      return data;
    } catch (error) {
      if (httpStatus(error) === 401) return null;
      throw error;
    }
  },

  async updateProfile(changes: ProfileChanges): Promise<void> {
    await apiClient.patch(`${ROOT}/me`, changes, INLINE_ERRORS);
  },

  async changePassword(
    currentPassword: string,
    newPassword: string,
  ): Promise<void> {
    await apiClient.post(
      `${ROOT}/me/password`,
      { currentPassword, newPassword },
      INLINE_ERRORS,
    );
  },

  async listKeys(): Promise<ApiKey[]> {
    const { data } = await apiClient.get<ApiKey[]>(
      `${ROOT}/me/keys`,
      INLINE_ERRORS,
    );
    return data;
  },

  async createKey(request: NewApiKey): Promise<CreatedApiKey> {
    const { data } = await apiClient.post<CreatedApiKey>(
      `${ROOT}/me/keys`,
      request,
      INLINE_ERRORS,
    );
    return data;
  },

  async deleteKey(id: string): Promise<void> {
    await apiClient.delete(`${ROOT}/me/keys/${segment(id)}`, INLINE_ERRORS);
  },

  async listAccounts(): Promise<Account[]> {
    const { data } = await apiClient.get<Account[]>(
      `${ROOT}/users`,
      INLINE_ERRORS,
    );
    return data;
  },

  async createAccount(request: NewAccount): Promise<void> {
    await apiClient.post(`${ROOT}/users`, request, INLINE_ERRORS);
  },

  async updateAccount(id: string, changes: AccountChanges): Promise<void> {
    await apiClient.patch(
      `${ROOT}/users/${segment(id)}`,
      changes,
      INLINE_ERRORS,
    );
  },

  /** Sets a temporary password; its owner must replace it at the next sign-in. */
  async resetPassword(id: string, password: string): Promise<void> {
    await apiClient.post(
      `${ROOT}/users/${segment(id)}/password`,
      { password },
      INLINE_ERRORS,
    );
  },

  async deleteAccount(id: string): Promise<void> {
    await apiClient.delete(`${ROOT}/users/${segment(id)}`, INLINE_ERRORS);
  },

  async audit(
    filters: AuditFilters,
    page: number,
    size: number,
  ): Promise<AuditPage> {
    const { data } = await apiClient.get<AuditPage>(`${ROOT}/audit`, {
      ...INLINE_ERRORS,
      params: { ...auditParams(filters), page, size },
    });
    return data;
  },

  /** Every record that matches, not only the page on screen. */
  async auditCsv(filters: AuditFilters): Promise<Blob> {
    const { data } = await apiClient.get<Blob>(`${ROOT}/audit.csv`, {
      ...INLINE_ERRORS,
      params: auditParams(filters),
      responseType: "blob",
    });
    return data;
  },
};
