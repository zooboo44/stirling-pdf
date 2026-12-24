import { useTranslation } from "react-i18next";
import { useState } from "react";
import { SignMenu } from "@editor/components/shared/signing/SignMenu";
import { useSignMenuEmpty } from "@editor/components/shared/signing/useSignMenuEmpty";
import { requestSigningIntent } from "@editor/utils/pendingSigningIntent";
import { useLocation, useNavigate } from "react-router-dom";
import { QuickNavRailContainer } from "@editor/components/shared/quickNav/QuickNavRailContainer";
import type { QuickNavEntry } from "@editor/components/shared/quickNav/QuickNavRailBase";
import type { ToolId } from "@editor/types/toolId";
import {
  useQuickNavHost,
  type QuickNavEntryId,
} from "@editor/contexts/QuickNavHostContext";
import { requestReaderMode } from "@editor/utils/pendingReaderMode";
import { EDITOR_BASENAME } from "@editor/routes/editorBasename";
import { DOCS_PATH, HAS_DOCS } from "@editor/routes/docsRoute";
import { stripBasePath } from "@editor/constants/app";

import { Icon } from "@editor/ui/Icon";

const SIZE = "1.125rem";

/** Entries come from the URL, not the app's context, so the rail survives a page change. */
export function QuickNavRailHost() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const host = useQuickNavHost();
  const [signMenuOpen, setSignMenuOpen] = useState(false);
  const appMounted = Boolean(host?.appMounted);

  const path = stripBasePath(pathname);
  const inSettings = path.startsWith("/settings");
  const inDocs = path.startsWith(DOCS_PATH);
  // Settings and the docs browser are pages in their own right, so the editor
  // is not current while you are on them.
  const inEditor = !inSettings && !inDocs;

  // Only the app knows its own default state.
  const returnHome = () => {
    const reset = host?.actions.current?.goToDefaultState;
    if (reset) reset();
    else navigate(EDITOR_BASENAME);
  };

  // The brand goes where the app launches; the Editor entry stays in the editor.
  const goToStartupView = () => {
    const start = host?.actions.current?.goToStartupView;
    if (start) start();
    else returnHome();
  };

  // Guarded where the app supplies a guard, so leaving mid-edit still prompts.
  const guarded = (leave: () => void) => {
    const guard = host?.actions.current?.requestNavigation;
    if (guard) guard(leave);
    else leave();
  };

  const go = (to: string) => guarded(() => navigate(to));

  // Through the app where possible: its route only selects a tool on a fresh mount.
  const openTool = (toolId: ToolId, route: string) => {
    const select = host?.actions.current?.selectTool;
    if (select) select(toolId);
    else go(route);
  };

  const openingTool = (id: ToolId) => ({ current: host?.activeTool === id });

  const unusable = (id: ToolId) => {
    const reason = host?.toolReasons?.[id];
    return { disabled: Boolean(reason), reason };
  };

  const hiddenTools = host?.hiddenTools ?? [];
  const hidden = (id: QuickNavEntryId) => hiddenTools.includes(id);
  const signMenuEmpty = useSignMenuEmpty(hiddenTools);

  // Reading is a surface of its own rather than a tool inside the editor, and it
  // leads the group because it is where most visits start.
  const reader: QuickNavEntry = {
    id: "reader",
    label: t("quickNav.reader", "Reader"),
    icon: <Icon name="book-open-text" size={SIZE} />,
    // Current means the surface you are on, not a switch left on.
    current: inEditor && Boolean(host?.readerMode),
    // From settings there is no editor to toggle - see pendingReaderMode.
    onClick: () => {
      const setMode = host?.actions.current?.setReaderMode;
      if (setMode) {
        setMode(!host?.readerMode);
        return;
      }
      requestReaderMode();
      go(EDITOR_BASENAME);
    },
  };

  const editor: QuickNavEntry = {
    id: "editor",
    label: t("quickNav.editor", "Editor"),
    icon: <Icon name="pencil" size={SIZE} />,
    // The library and reading are places of their own, not the editor with a
    // different centre.
    current:
      inEditor &&
      !host?.fileLibrary &&
      !host?.readerMode &&
      path !== "/shared-sign",
    onClick: () => {
      if (inEditor) {
        returnHome();
        return;
      }
      navigate(EDITOR_BASENAME);
    },
  };

  const signEntry: QuickNavEntry = {
    id: "sign",
    label: host?.signingBadge
      ? t("signMenu.triggerUnreadCount", "Sign · {{count}} unread sessions", {
          count: host.signingBadge,
        })
      : t("signMenu.title", "Sign"),
    icon: <Icon name="pen-tool" size={SIZE} />,
    badge: host?.signingBadge,
    badgeMax: null,
    badgeTone: "warning",
    current:
      host?.activeTool === "sign" ||
      host?.activeTool === "certSign" ||
      path === "/shared-sign",
    expanded: signMenuOpen,
    onClick: () => setSignMenuOpen((open) => !open),
    wrap: (button) => (
      <SignMenu
        opened={signMenuOpen}
        onClose={() => setSignMenuOpen(false)}
        reasons={host?.toolReasons ?? {}}
        hidden={hiddenTools}
        items={host?.signingItems ?? []}
        onOpenSigning={(intent) =>
          guarded(() => {
            requestSigningIntent(intent);
            navigate("/shared-sign");
          })
        }
        onSelect={(tool) =>
          openTool(tool, tool === "certSign" ? "/cert-sign" : "/sign")
        }
      >
        {button}
      </SignMenu>
    ),
  };

  const within: QuickNavEntry[] = [
    ...(!host?.hasOpenFromComputer
      ? []
      : [
          {
            id: "openFromComputer",
            label: t("fileSidebar.openFromComputer", "Open from computer"),
            icon: <Icon name="file-up" size={SIZE} />,
            testId: "files-button",
            tourId: "files-button",
            onClick: () => host?.actions.current?.openFromComputer?.(),
          },
        ]),
    {
      id: "files",
      label: t("fileSidebar.myFiles", "File library"),
      icon: <Icon name="folder" size={SIZE} />,
      current: Boolean(host?.fileLibrary),
      testId: "my-files-button",
      // Through the app where possible: the library is a view, not a route. From
      // settings there is no editor to ask, so the path carries it and HomePage seeds
      // the view on arrival. Unwrapped: setting the view runs the app's own
      // unsaved-changes check, and asking twice leaves the second ask nowhere to
      // prompt.
      onClick: () => {
        const show = host?.actions.current?.showFileLibrary;
        // Unwrapped: setting the view runs the app's own unsaved-changes check, and
        // asking twice leaves the second ask with nowhere to prompt.
        if (show) show();
        else go("/files");
      },
    },
    ...(hidden("automate")
      ? []
      : [
          {
            id: "automate",
            label: t("quickAccess.automate", "Automate"),
            icon: <Icon name="git-branch" size={SIZE} />,
            ...openingTool("automate"),
            ...unusable("automate"),
            onClick: () => openTool("automate", "/automate"),
          },
        ]),
    ...(signMenuEmpty ? [] : [signEntry]),
  ];

  // Reference material, not a workspace: it sits at the foot of the bar under a
  // question mark rather than competing with the workspaces for the top.
  const openDocs = HAS_DOCS ? () => go(DOCS_PATH) : undefined;

  // Inside settings a section change is a tab switch (replace); from an app it
  // is a navigation that remembers where to return to.
  const openSettingsAt = (target: string) => {
    if (inSettings) {
      guarded(() => navigate(target, { replace: true }));
      return;
    }
    go(target);
  };

  const signOutGuarded = () => {
    const signOut = host?.actions.current?.accountMenu?.signOut;
    if (signOut) guarded(signOut);
  };

  const resolveAccountMenu = () => {
    const menu = host?.actions.current?.accountMenu;
    return menu && { ...menu, signOut: menu.signOut && signOutGuarded };
  };

  // A route that isn't the app hides the bar - see useSuppressQuickNavRail.
  if (!appMounted || host?.chromeless) return null;

  return (
    <QuickNavRailContainer
      groups={[[reader, editor], within]}
      onReturnHome={() => guarded(goToStartupView)}
      identity={host?.identity ?? null}
      onOpenAccount={() => openSettingsAt("/settings")}
      onOpenAccountShortcut={openSettingsAt}
      resolveAccountMenu={resolveAccountMenu}
      // The avatar stands for the whole page, not just its own section.
      accountActive={inSettings}
      onOpenDocs={openDocs}
      docsActive={inDocs}
      onToggleNotifications={() =>
        host?.actions.current?.toggleNotifications?.()
      }
      notificationsOpen={host?.notificationsOpen}
    />
  );
}
