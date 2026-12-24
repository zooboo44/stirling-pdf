import type { TFunction } from "i18next";
import type {
  Account,
  AccountRole,
  SpaceRole,
} from "@editor/accounts/api/types";

export function roleLabel(role: AccountRole, t: TFunction): string {
  return role === "ADMIN"
    ? t("accounts.roles.admin", "Administrator")
    : t("accounts.roles.member", "Member");
}

export function spaceRoleLabel(role: SpaceRole, t: TFunction): string {
  const labels: Record<SpaceRole, string> = {
    OWNER: t("accounts.roles.owner", "Owner"),
    EDITOR: t("accounts.roles.editor", "Editor"),
    VIEWER: t("accounts.roles.viewer", "Viewer"),
  };
  return labels[role];
}

export function nameOf(
  account: Pick<Account, "username" | "displayName">,
): string {
  return account.displayName || account.username;
}
