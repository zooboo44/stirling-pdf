import { useId, type FormEvent, type ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { Button } from "@editor/ui/Button";
import { Modal } from "@editor/ui/Modal";
import "@editor/accounts/accounts.css";

export interface FormDialogProps {
  title: string;
  subtitle?: string;
  submitLabel: string;
  busy: boolean;
  error: string | null;
  disabled?: boolean;
  onSubmit: () => void;
  onClose: () => void;
  children: ReactNode;
}

/** Without this mark the dialog focuses its Close button, and Enter would discard the form. */
function startInFirstField(form: HTMLFormElement | null) {
  form
    ?.querySelector("input, select, textarea")
    ?.setAttribute("data-autofocus", "");
}

/** A dialog that is a real form, so Enter submits from any field. */
export function FormDialog({
  title,
  subtitle,
  submitLabel,
  busy,
  error,
  disabled,
  onSubmit,
  onClose,
  children,
}: FormDialogProps) {
  const { t } = useTranslation();
  const formId = useId();
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!busy && !disabled) onSubmit();
  };
  return (
    <Modal
      open
      onClose={onClose}
      title={title}
      subtitle={subtitle}
      disableBackdropClose
      footer={
        <>
          <Button variant="secondary" accent="neutral" onClick={onClose}>
            {t("accounts.actions.cancel", "Cancel")}
          </Button>
          <Button
            type="submit"
            form={formId}
            loading={busy}
            disabled={disabled}
          >
            {submitLabel}
          </Button>
        </>
      }
    >
      <form
        ref={startInFirstField}
        id={formId}
        className="accounts-form"
        onSubmit={submit}
        noValidate
      >
        {children}
        <ErrorNote>{error}</ErrorNote>
      </form>
    </Modal>
  );
}
