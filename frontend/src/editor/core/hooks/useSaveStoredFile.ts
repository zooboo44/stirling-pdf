import { useCallback, useMemo } from "react";
import { useTranslation } from "react-i18next";
import { alert } from "@editor/components/toast";
import { useFileActions } from "@editor/contexts/FileContext";
import { downloadFile } from "@editor/services/downloadService";
import { fileStorage } from "@editor/services/fileStorage";
import { enforceExportPolicies } from "@editor/services/policyExport";
import type { StirlingFileStub } from "@editor/types/fileContext";

export type SaveOutcome = "saved" | "cancelled" | "failed";

export interface SaveOptions {
  /** Export policies already ran on the file passed in, so they do not run again. */
  policiesEnforced?: boolean;
}

export interface SaveStoredFile {
  /** Edited since it was last written to its disk path. */
  isUnsaved: (stub: StirlingFileStub) => boolean;
  /** Save where the toolbar's Save would; nothing to do when that home already
   *  holds this version. */
  saveStoredFile: (
    stub: StirlingFileStub,
    file?: File,
    options?: SaveOptions,
  ) => Promise<SaveOutcome>;
}

/** The toolbar's Save for one stored file, for every place that saves. */
export function useSaveStoredFile(): SaveStoredFile {
  const { t } = useTranslation();
  const { actions } = useFileActions();

  const saveStoredFile = useCallback(
    async (
      stub: StirlingFileStub,
      file?: File,
      { policiesEnforced = false }: SaveOptions = {},
    ): Promise<SaveOutcome> => {
      const fail = (body: string): SaveOutcome => {
        alert({
          alertType: "error",
          title: t("fileEditor.saveFailed", "Save failed"),
          body,
          privateBody: true,
          expandable: false,
        });
        return "failed";
      };
      // Its home already holds this version, and a rewrite would only wake the
      // disk watcher. A file flagged as changed on disk is not current: saving
      // is how the user keeps their version over the disk one.
      const homeCurrent =
        Boolean(stub.localFilePath) && !isUnsaved(stub) && !stub.diskConflictAt;
      if (homeCurrent) return "saved";
      try {
        const source = file ?? (await fileStorage.getStirlingFile(stub.id));
        if (!source)
          return fail(
            t(
              "fileSidebar.dataLostBody",
              "Couldn't find this file's contents. Add it again to keep working with it.",
            ),
          );
        const [enforced] = policiesEnforced
          ? [source]
          : await enforceExportPolicies([source], [stub.id]);
        const data = enforced ?? source;
        const result = await downloadFile({
          data,
          // Stub name, not File.name: a rename only writes the stub.
          filename: stub.name,
          localPath: stub.localFilePath,
          fileId: stub.id,
        });
        if (result.cancelled) return "cancelled";
        if (result.savedPath)
          actions.updateStirlingFileStub(stub.id, {
            localFilePath: stub.localFilePath ?? result.savedPath,
            isDirty: false,
          });
        return "saved";
      } catch (error) {
        return fail(error instanceof Error ? error.message : String(error));
      }
    },
    [actions, t],
  );

  return useMemo(() => ({ isUnsaved, saveStoredFile }), [saveStoredFile]);
}

function isUnsaved(stub: StirlingFileStub): boolean {
  return Boolean(stub.isDirty && stub.localFilePath);
}
