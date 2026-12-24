/** Response and request shapes of the accounts and spaces endpoints (docs/developer/ACCOUNTS.md). */

export type AccountRole = "ADMIN" | "MEMBER";
export type SpaceRole = "VIEWER" | "EDITOR" | "OWNER";

/** Timestamps are ISO-8601 strings. */
export interface Account {
  id: string;
  username: string;
  displayName: string | null;
  email: string | null;
  role: AccountRole;
  enabled: boolean;
  /** Held back for a while after too many failed sign-ins. */
  locked: boolean;
  mustChangePassword: boolean;
  createdAt: string | null;
  lastSignInAt: string | null;
  /** False for an account that only signs in through a provider. */
  hasPassword: boolean;
}

export interface SignInProvider {
  id: string;
  label: string;
}

export interface AccountsStatus {
  setupRequired: boolean;
  passwordSignIn: boolean;
  providers: SignInProvider[];
}

export interface SetupRequest {
  code: string;
  username: string;
  password: string;
}

export interface ProfileChanges {
  displayName?: string;
  email?: string;
}

export interface ApiKey {
  id: string;
  label: string;
  prefix: string;
  createdAt: string | null;
  lastUsedAt: string | null;
  expiresAt: string | null;
}

export interface NewApiKey {
  label: string;
  expiresAt: string | null;
}

/** The only response that ever carries the key itself. */
export interface CreatedApiKey extends Omit<ApiKey, "lastUsedAt"> {
  key: string;
}

export interface NewAccount {
  username: string;
  password: string;
  displayName?: string;
  email?: string;
  role: AccountRole;
  mustChangePassword: boolean;
}

export interface AccountChanges {
  displayName?: string;
  email?: string;
  role?: AccountRole;
  enabled?: boolean;
}

export type AuditOutcome = "SUCCESS" | "FAILURE";

export interface AuditRecord {
  id: string;
  at: string;
  /** A username, `anonymous` or `system`. */
  actor: string | null;
  action: string;
  target: string | null;
  outcome: AuditOutcome;
  clientIp: string | null;
  details: Record<string, unknown> | string | null;
}

/** `from` and `to` are ISO-8601 instants. */
export interface AuditFilters {
  from?: string;
  to?: string;
  actor?: string;
  action?: string;
}

export interface AuditPage {
  items: AuditRecord[];
  /** Zero-based. */
  page: number;
  size: number;
  total: number;
}

export interface SpaceMember {
  accountId: string;
  username: string;
  displayName: string | null;
  role: SpaceRole;
}

export interface Space {
  id: string;
  name: string;
  /** What the signed-in account may do here. */
  role: SpaceRole;
  createdAt: string | null;
  members: SpaceMember[];
}

export interface SpaceFile {
  id: string;
  name: string;
  size: number;
  uploadedBy: string | null;
  uploadedAt: string | null;
}
