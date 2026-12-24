import fs from "node:fs";

/** The names src/editor/core/icons/icons.ts maps. */
export function iconNames(file: string): string[] {
  const src = fs.readFileSync(file, "utf8");
  return [...src.matchAll(/^ {2}"?([a-z0-9][a-z0-9-]*)"?: \{/gm)].map(
    (m) => m[1],
  );
}
