import { StirlingFileStub } from "@editor/types/fileContext";
import type { FolderId, FolderRecord } from "@editor/types/folder";

export type FileOrigin = "local" | "cloud";

/** Browser-only files have neither a server copy nor a link to a file on disk. */
export function isBrowserOnlyFile(file: StirlingFileStub): boolean {
  return getFileOrigin(file) === "local" && !file.localFilePath;
}

/** Local includes browser and disk copies without server storage. */
export function getFileOrigin(file: StirlingFileStub): FileOrigin {
  if (file.remoteStorageId) {
    return "cloud";
  }
  return "local";
}

/** Local files without a known folder are hidden from Pagewright library but remain in Recents. */
export function isUnfiledLocalFile(
  file: StirlingFileStub,
  foldersById: ReadonlyMap<FolderId, FolderRecord>,
): boolean {
  return (
    getFileOrigin(file) === "local" &&
    (!file.folderId || !foldersById.has(file.folderId))
  );
}
