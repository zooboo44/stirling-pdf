import { lazy, Suspense, type ReactNode } from "react";
import type { TFunction } from "i18next";
import type { ConfigNavSection } from "@editor/components/shared/config/types";
import { Skeleton } from "@editor/ui/Skeleton";

const MyAccountPage = lazy(
  () => import("@editor/accounts/settings/MyAccountPage"),
);
const SpacesPage = lazy(() => import("@editor/accounts/settings/SpacesPage"));
const PeoplePage = lazy(() => import("@editor/accounts/settings/PeoplePage"));
const AuditPage = lazy(() => import("@editor/accounts/settings/AuditPage"));

function deferred(page: ReactNode) {
  return <Suspense fallback={<Skeleton lines={4} />}>{page}</Suspense>;
}

/** The settings groups a signed-in account gets; administration only for administrators. */
export function createAccountNavSections(
  t: TFunction,
  isAdmin: boolean,
): ConfigNavSection[] {
  const own: ConfigNavSection = {
    id: "accounts-own",
    title: t("accounts.nav.own", "You"),
    items: [
      {
        key: "account",
        label: t("accounts.nav.mine", "My account"),
        description: t(
          "accounts.nav.mineAbout",
          "Your details, password and API keys.",
        ),
        icon: "circle-user",
        component: deferred(<MyAccountPage />),
      },
      {
        key: "spaces",
        label: t("accounts.nav.spaces", "Spaces"),
        description: t(
          "accounts.nav.spacesAbout",
          "Files kept on this server and shared with the people you choose.",
        ),
        icon: "folders",
        component: deferred(<SpacesPage />),
      },
    ],
  };
  if (!isAdmin) return [own];
  return [
    own,
    {
      id: "accounts-server",
      title: t("accounts.nav.server", "This server"),
      items: [
        {
          key: "people",
          label: t("accounts.nav.people", "People"),
          description: t(
            "accounts.nav.peopleAbout",
            "Everyone who can sign in, and what they may do.",
          ),
          icon: "users",
          component: deferred(<PeoplePage />),
        },
        {
          key: "audit",
          label: t("accounts.nav.audit", "Audit log"),
          description: t(
            "accounts.nav.auditAbout",
            "Who signed in, what they changed and which tools they ran.",
          ),
          icon: "clipboard-list",
          component: deferred(<AuditPage />),
        },
      ],
    },
  ];
}
