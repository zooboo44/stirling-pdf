import { describe, expect, it } from "vitest";
import type { PdfAccess } from "@editor/services/pdfAccessService";
import { pdfEditingLocked } from "@editor/services/pdfPermissions";

const base: PdfAccess = {
  password: "",
  encrypted: true,
  requiresOpeningPassword: false,
  signed: false,
  ownerAuthenticated: false,
  honorOwnerPasswords: true,
  permissions: 0,
  pageCount: 1,
};

describe("pdfEditingLocked", () => {
  it("locks an unread or password-encrypted file", () => {
    expect(pdfEditingLocked(undefined)).toBe(true);
    expect(pdfEditingLocked(base)).toBe(true);
    expect(pdfEditingLocked({ ...base, encrypted: false })).toBe(false);
  });
});
