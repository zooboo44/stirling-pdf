import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { useAction } from "@editor/accounts/components/useAction";
import { describeError } from "@editor/accounts/api/errors";
import { Button } from "@editor/ui/Button";
import { Modal } from "@editor/ui/Modal";
import "@editor/accounts/accounts.css";

export interface ConfirmDialogProps {
  title: string;
  children: ReactNode;
  confirmLabel: string;
  /** The dialog closes when this resolves, and stays open with the reason when it rejects. */
  onConfirm: () => Promise<void>;
  onClose: () => void;
  /** Wording for refusals with a specific cause here; see describeError. */
  known?: Partial<Record<string, string>>;
}

/** Asks before something that cannot be undone. Mount it only while the question is open. */
export function ConfirmDialog({
  title,
  children,
  confirmLabel,
  onConfirm,
  onClose,
  known,
}: ConfirmDialogProps) {
  const { t } = useTranslation();
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, known),
  );
  return (
    <Modal
      open
      onClose={onClose}
      title={title}
      width="sm"
      footer={
        <>
          <Button variant="secondary" accent="neutral" onClick={onClose}>
            {t("accounts.actions.cancel", "Cancel")}
          </Button>
          <Button
            accent="danger"
            loading={busy}
            onClick={async () => {
              if (await run(onConfirm)) onClose();
            }}
          >
            {confirmLabel}
          </Button>
        </>
      }
    >
      <div className="accounts-form">
        <p className="accounts-text">{children}</p>
        <ErrorNote>{error}</ErrorNote>
      </div>
    </Modal>
  );
}
