import type { AxiosRequestConfig } from "axios";
import apiClient from "@editor/services/apiClient";
import type { Space, SpaceFile, SpaceRole } from "@editor/accounts/api/types";

const ROOT = "/api/v1/spaces";

/** The spaces page shows its own errors, so the global toast stays quiet. */
const INLINE_ERRORS: AxiosRequestConfig = {
  suppressErrorToast: true,
  skipAuthRedirect: true,
};

const segment = encodeURIComponent;
const spaceUrl = (id: string) => `${ROOT}/${segment(id)}`;
const memberUrl = (id: string, accountId: string) =>
  `${spaceUrl(id)}/members/${segment(accountId)}`;
const fileUrl = (id: string, fileId: string) =>
  `${spaceUrl(id)}/files/${segment(fileId)}`;

export const spacesClient = {
  async list(): Promise<Space[]> {
    const { data } = await apiClient.get<Space[]>(ROOT, INLINE_ERRORS);
    return data;
  },

  async create(name: string): Promise<void> {
    await apiClient.post(ROOT, { name }, INLINE_ERRORS);
  },

  async rename(id: string, name: string): Promise<void> {
    await apiClient.patch(spaceUrl(id), { name }, INLINE_ERRORS);
  },

  async remove(id: string): Promise<void> {
    await apiClient.delete(spaceUrl(id), INLINE_ERRORS);
  },

  async addMember(
    id: string,
    username: string,
    role: SpaceRole,
  ): Promise<void> {
    await apiClient.post(
      `${spaceUrl(id)}/members`,
      { username, role },
      INLINE_ERRORS,
    );
  },

  async setMemberRole(
    id: string,
    accountId: string,
    role: SpaceRole,
  ): Promise<void> {
    await apiClient.put(memberUrl(id, accountId), { role }, INLINE_ERRORS);
  },

  async removeMember(id: string, accountId: string): Promise<void> {
    await apiClient.delete(memberUrl(id, accountId), INLINE_ERRORS);
  },

  async listFiles(id: string): Promise<SpaceFile[]> {
    const { data } = await apiClient.get<SpaceFile[]>(
      `${spaceUrl(id)}/files`,
      INLINE_ERRORS,
    );
    return data;
  },

  async uploadFile(id: string, file: File): Promise<void> {
    const form = new FormData();
    form.append("file", file);
    await apiClient.post(`${spaceUrl(id)}/files`, form, INLINE_ERRORS);
  },

  async downloadFile(id: string, fileId: string): Promise<Blob> {
    const { data } = await apiClient.get<Blob>(fileUrl(id, fileId), {
      ...INLINE_ERRORS,
      responseType: "blob",
    });
    return data;
  },

  async deleteFile(id: string, fileId: string): Promise<void> {
    await apiClient.delete(fileUrl(id, fileId), INLINE_ERRORS);
  },
};
