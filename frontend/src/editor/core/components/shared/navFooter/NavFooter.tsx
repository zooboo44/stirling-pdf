import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Tooltip } from "@mantine/core";
import { Icon } from "@editor/ui/Icon";
import { Avatar, NavSurface } from "@editor/ui";
import "@editor/components/shared/navFooter/NavFooter.css";
import { PrivateContent } from "@editor/components/shared/PrivateContent";
import { privateContentClassName } from "@editor/components/shared/privateContentClassName";

export interface NavFooterProps {
  /** Name shown next to the avatar, and the source of its initials fallback. */
  displayName: string;
  /** Profile picture; initials are drawn when absent or the URL fails to load. */
  profilePictureUrl?: string | null;
  /** Omit to render the account row as static text (no settings affordance). */
  onOpenSettings?: () => void;
  /** False where the rail owns the account control, so only one avatar is drawn. */
  showAccount?: boolean;
  /** Icon-rail state: labels collapse to tooltips. */
  collapsed?: boolean;
  className?: string;
}

/**
 * Whether the enter animation has already played this page session. The rows
 * are seeded from cache now, so they're present from first paint and every
 * later mount would otherwise replay the
 * animation on content that never changed, which reads as the UI twitching.
 */
let hasPlayedEnter = false;

/** The account row at the foot of the sidebar: avatar, name, settings. */
export function NavFooter({
  displayName,
  profilePictureUrl,
  onOpenSettings,
  showAccount = true,
  collapsed = false,
  className,
}: NavFooterProps) {
  const { t } = useTranslation();
  const [animate] = useState(() => {
    if (hasPlayedEnter) return false;
    hasPlayedEnter = true;
    return true;
  });

  const settingsLabel = t("fileSidebar.openSettings", "Open settings");
  const accountLabel = onOpenSettings
    ? `${displayName} - ${settingsLabel}`
    : displayName;

  if (!showAccount) return null;

  return (
    <NavSurface
      className={["nav-footer", className ?? ""].filter(Boolean).join(" ")}
      data-collapsed={collapsed || undefined}
      data-animate={animate || undefined}
    >
      <div className="nav-footer__slot">
        <Tooltip
          label={<PrivateContent>{accountLabel}</PrivateContent>}
          position="right"
          withinPortal
          disabled={!collapsed}
        >
          <button
            type="button"
            className={`nav-footer__row nav-footer__account ${privateContentClassName}`}
            // Called with no args: a handler with an optional param must not get the event.
            onClick={onOpenSettings ? () => onOpenSettings() : undefined}
            disabled={!onOpenSettings}
            data-testid={onOpenSettings ? "config-button" : undefined}
            data-tour={onOpenSettings ? "config-button" : undefined}
            aria-label={accountLabel}
          >
            {/* Decorative: the button's own label already names the account. */}
            <span aria-hidden>
              <Avatar
                size="sm"
                name={displayName}
                src={profilePictureUrl ?? undefined}
              />
            </span>
            {!collapsed && (
              <span className="nav-footer__row-label sidebar-content-fade">
                {displayName}
              </span>
            )}
            {onOpenSettings && !collapsed && (
              <span className="nav-footer__trailing" aria-hidden>
                <Icon name="settings" size={"1.1rem"} />
              </span>
            )}
          </button>
        </Tooltip>
      </div>
    </NavSurface>
  );
}
