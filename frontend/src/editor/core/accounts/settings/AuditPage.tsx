import { useState, type FormEvent } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import type { TFunction } from "i18next";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import type { AuditFilters, AuditRecord } from "@editor/accounts/api/types";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { formatTime } from "@editor/accounts/components/formatTime";
import { QueryNote } from "@editor/accounts/components/QueryNote";
import { useAction } from "@editor/accounts/components/useAction";
import { SettingsEmptyState } from "@editor/components/shared/config/SettingsEmptyState";
import { qk } from "@editor/query/keys";
import { downloadBlob } from "@editor/utils/downloadUtils";
import { Button } from "@editor/ui/Button";
import { CodeBlock } from "@editor/ui/CodeBlock";
import { column, DataTable } from "@editor/ui/DataTable";
import { FormField } from "@editor/ui/FormField";
import { Icon } from "@editor/ui/Icon";
import { Input } from "@editor/ui/Input";
import { Modal } from "@editor/ui/Modal";
import "@editor/accounts/accounts.css";

const PAGE_SIZE = 50;

/** What the filter boxes hold. Days are `YYYY-MM-DD` in the reader's own time zone. */
interface FilterForm {
  fromDay: string;
  toDay: string;
  actor: string;
  action: string;
}

const NO_FILTERS: FilterForm = {
  fromDay: "",
  toDay: "",
  actor: "",
  action: "",
};

function startOfDay(day: string, plusDays = 0): string | undefined {
  const [year, month, date] = day.split("-").map(Number);
  if (!year || !month || !date) return undefined;
  return new Date(year, month - 1, date + plusDays).toISOString();
}

/** The last day is included whole, so the range ends a moment before the next one starts. */
function endOfDay(day: string): string | undefined {
  const next = startOfDay(day, 1);
  return next && new Date(Date.parse(next) - 1).toISOString();
}

function toFilters(form: FilterForm): AuditFilters {
  return {
    from: startOfDay(form.fromDay),
    to: endOfDay(form.toDay),
    actor: form.actor.trim() || undefined,
    action: form.action.trim() || undefined,
  };
}

function actorName(actor: string | null, t: TFunction): string {
  if (!actor || actor === "anonymous") {
    return t("accounts.audit.nobody", "Not signed in");
  }
  if (actor === "system") return t("accounts.audit.system", "The server");
  return actor;
}

/** Details arrive as JSON, already parsed or still as text. */
function readableDetails(details: AuditRecord["details"]): string {
  if (typeof details !== "string")
    return JSON.stringify(details ?? {}, null, 2);
  try {
    return JSON.stringify(JSON.parse(details), null, 2);
  } catch {
    return details;
  }
}

export default function AuditPage() {
  const { t } = useTranslation();
  const [form, setForm] = useState(NO_FILTERS);
  const [filters, setFilters] = useState<AuditFilters>({});
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<AuditRecord | null>(null);
  const { data, error, isPending, isFetching, refetch } = useQuery({
    queryKey: qk.accountAudit(filters, page, PAGE_SIZE),
    queryFn: () => accountsClient.audit(filters, page, PAGE_SIZE),
    placeholderData: keepPreviousData,
    staleTime: 0,
  });
  const exporting = useAction((failure) => describeError(failure, t));

  const edit = (change: Partial<FilterForm>) =>
    setForm((current) => ({ ...current, ...change }));
  const show = (next: FilterForm) => {
    setForm(next);
    setFilters(toFilters(next));
    setPage(0);
  };
  const apply = (event: FormEvent) => {
    event.preventDefault();
    show(form);
  };

  const total = data?.total ?? 0;
  const pages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  const columns = [
    column.muted<AuditRecord>({
      key: "at",
      header: t("accounts.audit.time", "Time"),
      get: (record) => formatTime(record.at),
    }),
    column.text<AuditRecord>({
      key: "actor",
      header: t("accounts.audit.actor", "Who"),
      get: (record) => actorName(record.actor, t),
      privateContent: true,
    }),
    column.mono<AuditRecord>({
      key: "action",
      header: t("accounts.audit.action", "Action"),
      get: (record) => record.action,
    }),
    column.muted<AuditRecord>({
      key: "target",
      header: t("accounts.audit.target", "Target"),
      get: (record) => record.target,
      privateContent: true,
    }),
    column.badge<AuditRecord>({
      key: "outcome",
      header: t("accounts.audit.outcome", "Result"),
      get: (record) =>
        record.outcome === "SUCCESS"
          ? { tone: "success", label: t("accounts.audit.success", "Done") }
          : { tone: "danger", label: t("accounts.audit.failure", "Refused") },
    }),
    column.muted<AuditRecord>({
      key: "clientIp",
      header: t("accounts.audit.address", "Address"),
      get: (record) => record.clientIp,
      privateContent: true,
    }),
  ];

  return (
    <div className="settings-section-container accounts-page">
      <form className="accounts-toolbar" onSubmit={apply}>
        <FormField label={t("accounts.audit.from", "From")}>
          <Input
            type="date"
            max={form.toDay || undefined}
            value={form.fromDay}
            onChange={(event) => edit({ fromDay: event.target.value })}
          />
        </FormField>
        <FormField label={t("accounts.audit.to", "To")}>
          <Input
            type="date"
            min={form.fromDay || undefined}
            value={form.toDay}
            onChange={(event) => edit({ toDay: event.target.value })}
          />
        </FormField>
        <FormField
          className="accounts-toolbar__grow"
          label={t("accounts.audit.actor", "Who")}
        >
          <Input
            placeholder={t("accounts.fields.username", "Username")}
            value={form.actor}
            onChange={(event) => edit({ actor: event.target.value })}
          />
        </FormField>
        <FormField
          className="accounts-toolbar__grow"
          label={t("accounts.audit.action", "Action")}
        >
          <Input
            value={form.action}
            onChange={(event) => edit({ action: event.target.value })}
          />
        </FormField>
        <Button type="submit">{t("accounts.audit.apply", "Show")}</Button>
        <Button
          variant="secondary"
          accent="neutral"
          onClick={() => show(NO_FILTERS)}
        >
          {t("accounts.audit.reset", "Clear")}
        </Button>
        <Button
          className="accounts-toolbar__end"
          variant="secondary"
          accent="neutral"
          leftSection={<Icon name="download" size={16} />}
          loading={exporting.busy}
          onClick={() =>
            void exporting.run(async () =>
              downloadBlob(await accountsClient.auditCsv(filters), "audit.csv"),
            )
          }
        >
          {t("accounts.audit.export", "Export as CSV")}
        </Button>
      </form>
      <ErrorNote>{exporting.error}</ErrorNote>
      {error ? (
        <QueryNote error={error} onRetry={() => void refetch()} />
      ) : (
        <>
          <DataTable
            variant="compact"
            caption={t("accounts.nav.audit", "Audit log")}
            columns={columns}
            rows={data?.items ?? []}
            rowKey={(record) => record.id}
            onRowClick={setOpened}
            rowAffordance="chevron"
            loading={isPending}
            empty={
              <SettingsEmptyState
                icon="clipboard-list"
                title={t("accounts.audit.emptyTitle", "Nothing recorded")}
              >
                {t(
                  "accounts.audit.emptyBody",
                  "No events fit these filters. Try a longer period or clear them.",
                )}
              </SettingsEmptyState>
            }
          />
          <nav
            className="accounts-pager"
            aria-label={t("accounts.audit.pages", "Audit log pages")}
          >
            <span role="status">
              {t("accounts.audit.position", "Page {{page}} of {{pages}}", {
                page: page + 1,
                pages,
              })}
            </span>
            <Button
              variant="secondary"
              accent="neutral"
              disabled={page === 0 || isFetching}
              onClick={() => setPage((current) => current - 1)}
            >
              {t("accounts.audit.newer", "Newer")}
            </Button>
            <Button
              variant="secondary"
              accent="neutral"
              disabled={page + 1 >= pages || isFetching}
              onClick={() => setPage((current) => current + 1)}
            >
              {t("accounts.audit.older", "Older")}
            </Button>
          </nav>
        </>
      )}
      {opened && (
        <Modal
          open
          onClose={() => setOpened(null)}
          title={opened.action}
          subtitle={formatTime(opened.at)}
        >
          <CodeBlock
            lang="json"
            caption={t("accounts.audit.details", "Details")}
            code={readableDetails(opened.details)}
          />
        </Modal>
      )}
    </div>
  );
}
