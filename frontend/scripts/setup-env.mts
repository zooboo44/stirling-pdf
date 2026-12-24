/**
 * Ensures `.env.local` exists so developers have a place to put overrides
 * without touching the committed `.env`. Vite layers it on top automatically.
 */

import { existsSync, writeFileSync } from "fs";
import { dirname, join, resolve } from "path";
import { fileURLToPath } from "url";

// .env files live next to the editor's vite.config.ts (frontend/).
// Resolve relative to this script regardless of where the build was invoked.
const scriptDir = dirname(fileURLToPath(import.meta.url));
const root = resolve(scriptDir, "..");

function template(parent: string): string {
  return [
    "###############################################################################",
    `# Local overrides for \`frontend/${parent}\``,
    "# Put API keys and machine-specific settings here. Any variable defined here",
    `# takes precedence over the committed \`${parent}\``,
    "###############################################################################",
    "",
  ].join("\n");
}

function ensureLocalFile(localFile: string, parentFile: string): void {
  const localPath = join(root, localFile);
  if (!existsSync(localPath)) {
    writeFileSync(localPath, template(parentFile));
    console.log(`setup-env: created empty ${localFile} for local overrides`);
  }
}

ensureLocalFile(".env.local", ".env");
