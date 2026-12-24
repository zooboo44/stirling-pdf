import fs from "fs";
import path from "path";
import { describe, expect, it } from "vitest";
import { EXTENDED_SESSION_OPERATIONS } from "@editor/services/rightsManagedSession";
import { PdfPermissionFlag } from "@embedpdf/models";

const REPO_ROOT = path.resolve(__dirname, "../../../../..");
const javaSource = (file: string) =>
  fs.readFileSync(path.join(REPO_ROOT, file), "utf8");

const SESSION_PERMISSIONS = javaSource(
  "app/core/src/main/java/stirling/software/SPDF/service/PdfSessionPermissions.java",
);

function endpointsIn(text: string): string[] {
  return [...text.matchAll(/"(\/api\/v1\/[^"]+)"/g)].map((m) => m[1]);
}

const JAVA_PERMISSIONS: [RegExp, PdfPermissionFlag][] = [
  [/\bassemble\b/, PdfPermissionFlag.AssembleDocument],
  [/canExtractContent\(\)/, PdfPermissionFlag.CopyContents],
  [/canModifyAnnotations\(\)/, PdfPermissionFlag.ModifyAnnotations],
  [/canModify\(\)/, PdfPermissionFlag.ModifyContents],
];

function javaSessionOperations(): Map<string, PdfPermissionFlag[]> {
  const body = SESSION_PERMISSIONS.slice(
    SESSION_PERMISSIONS.indexOf("boolean extendedOperationPermitted("),
    SESSION_PERMISSIONS.indexOf("default -> throw"),
  );
  const operations = new Map<string, PdfPermissionFlag[]>();
  for (const [, endpoints, rule] of body.matchAll(
    /case\s+((?:"[^"]+",?\s*)+)->([^;]*);/g,
  )) {
    const flags = JAVA_PERMISSIONS.filter(([pattern]) => pattern.test(rule))
      .map(([, flag]) => flag)
      .sort();
    for (const endpoint of endpointsIn(endpoints))
      operations.set(endpoint, flags);
  }
  return operations;
}

describe("Protected-session endpoint permissions (frontend ↔ backend)", () => {
  it("asks for the same PDF permissions per tool added with Purview", () => {
    const frontend = new Map(
      [...EXTENDED_SESSION_OPERATIONS].map(([endpoint, flags]) => [
        endpoint,
        [...flags].sort(),
      ]),
    );
    expect(frontend).toEqual(javaSessionOperations());
  });
});
