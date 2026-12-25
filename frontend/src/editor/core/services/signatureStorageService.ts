import type { SavedSignature } from "@editor/types/signature";

export type StorageType = "backend" | "localStorage";

const STORAGE_KEY = "stirling:saved-signatures:v1";

function read(): SavedSignature[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    return (JSON.parse(raw) as SavedSignature[]).map((signature) => ({
      ...signature,
      scope: "localStorage" as const,
    }));
  } catch {
    return [];
  }
}

// Throws once the browser's storage is full.
function write(signatures: SavedSignature[]): void {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(signatures));
}

/** Saved signatures, kept in this browser only. */
export const signatureStorageService = {
  async getStorageType(): Promise<StorageType> {
    return "localStorage";
  },

  async loadSignatures(): Promise<SavedSignature[]> {
    return read();
  },

  async saveSignature(signature: SavedSignature): Promise<void> {
    signature.scope = "localStorage";
    const signatures = read();
    const index = signatures.findIndex((entry) => entry.id === signature.id);
    if (index >= 0) signatures[index] = signature;
    else signatures.unshift(signature);
    write(signatures);
  },

  async deleteSignature(id: string): Promise<void> {
    write(read().filter((entry) => entry.id !== id));
  },

  async updateSignatureLabel(id: string, label: string): Promise<void> {
    const signatures = read();
    const signature = signatures.find((entry) => entry.id === id);
    if (!signature) return;
    signature.label = label;
    signature.updatedAt = Date.now();
    write(signatures);
  },
};
