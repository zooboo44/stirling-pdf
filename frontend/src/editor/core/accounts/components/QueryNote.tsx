import { useTranslation } from "react-i18next";
import { describeError } from "@editor/accounts/api/errors";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { Button } from "@editor/ui/Button";
import "@editor/accounts/accounts.css";

/** Stands in for a list that could not be loaded. */
export function QueryNote({
  error,
  onRetry,
}: {
  error: unknown;
  onRetry: () => void;
}) {
  const { t } = useTranslation();
  return (
    <div className="accounts-retry">
      <ErrorNote>{describeError(error, t)}</ErrorNote>
      <Button variant="secondary" accent="neutral" onClick={onRetry}>
        {t("accounts.actions.retry", "Try again")}
      </Button>
    </div>
  );
}
