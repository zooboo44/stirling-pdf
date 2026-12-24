import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Wordmark } from "@editor/components/shared/Wordmark";
import { Spinner } from "@editor/ui/Spinner";
import "@editor/accounts/accounts.css";

/** The page around every screen shown before the app opens. */
export function EntryLayout({
  title,
  intro,
  children,
}: {
  title: string;
  intro?: ReactNode;
  children: ReactNode;
}) {
  return (
    <main className="accounts-entry">
      <div className="accounts-entry__panel">
        <Wordmark className="accounts-entry__mark" alt="Stirling PDF" />
        <header className="accounts-entry__header">
          <h1 className="accounts-entry__title">{title}</h1>
          {intro && <p className="accounts-text">{intro}</p>}
        </header>
        {children}
      </div>
    </main>
  );
}

export function EntryLoading() {
  const { t } = useTranslation();
  return (
    <main className="accounts-entry">
      <Spinner size="lg" label={t("accounts.entry.loading", "Opening")} />
    </main>
  );
}
