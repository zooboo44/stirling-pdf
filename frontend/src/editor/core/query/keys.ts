/** Editor query keys: ["editor", <resource>, ...params]. */
export const qk = {
  accountAudit: (filters: object, page: number, size: number) =>
    ["editor", "accountAudit", filters, page, size] as const,
  accountKeys: () => ["editor", "accountKeys"] as const,
  accountPeople: () => ["editor", "accountPeople"] as const,
  /** The signed-in account, or null; owned by AccountSessionProvider. */
  accountSession: () => ["editor", "accountSession"] as const,
  /** How this server lets people in: first-run setup, passwords, providers. */
  accountStatus: () => ["editor", "accountStatus"] as const,
  appConfig: () => ["editor", "appConfig"] as const,
  endpointsAvailability: () => ["editor", "endpointsAvailability"] as const,
  endpointEnabled: (endpoint: string) =>
    ["editor", "endpointEnabled", endpoint] as const,
  footerInfo: () => ["editor", "footerInfo"] as const,
  groupEnabled: (group: string) => ["editor", "groupEnabled", group] as const,
  ocrLanguages: (endpoint: string) =>
    ["editor", "ocrLanguages", endpoint] as const,
  /** Languages the app's own OCR backend can add, when it can install them. */
  ocrLanguageCatalog: () => ["editor", "ocrLanguageCatalog"] as const,
  /** Per-state file counts for one processing folder, polled while on screen. */
  processingFolderCounts: (recordId: string) =>
    ["editor", "processingFolderCounts", recordId] as const,
  /** Every processing-folder record; shared by every folder row on the files page. */
  processingFolders: () => ["editor", "processingFolders"] as const,
  /** A working folder's per-file pipeline states, polled while it is open. */
  processingFolderFiles: (recordId: string) =>
    ["editor", "processingFolderFiles", recordId] as const,
  spaces: () => ["editor", "spaces"] as const,
  spaceFiles: (spaceId: string) => ["editor", "spaceFiles", spaceId] as const,
  toolRecommendations: (context: string, limit: number, completions: number) =>
    ["editor", "toolRecommendations", context, limit, completions] as const,
  toolWorkflows: (userId: string | null, limit: number) =>
    ["editor", "toolWorkflows", userId, limit] as const,
} as const;
