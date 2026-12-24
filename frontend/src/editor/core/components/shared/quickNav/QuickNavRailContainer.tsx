import { NavSurface } from "@editor/ui/NavSurface";
import { QuickNavBrand } from "@editor/components/shared/quickNav/QuickNavBrand";
import type {
  QuickNavAccountMenu,
  QuickNavIdentity,
} from "@editor/contexts/QuickNavHostContext";
import {
  QuickNavRailBase,
  type QuickNavRailBaseProps,
} from "@editor/components/shared/quickNav/QuickNavRailBase";
import { QuickNavRailAccount } from "@editor/components/shared/quickNav/QuickNavRailAccount";
import { QuickNavRailNotifications } from "@editor/components/shared/quickNav/QuickNavRailNotifications";
import "@editor/components/shared/quickNav/QuickNavRailContainer.css";

export type {
  QuickNavEntry,
  QuickNavTarget,
} from "@editor/components/shared/quickNav/QuickNavRailBase";

export interface QuickNavRailContainerProps extends Omit<
  QuickNavRailBaseProps,
  "footer"
> {
  /** The rail owns the account control, so the sidebars drop their own row. */
  onOpenAccount?: () => void;
  /** Where the account menu's shortcuts navigate; defaults to opening settings. */
  onOpenAccountShortcut?: (to: string) => void;
  resolveAccountMenu?: () => QuickNavAccountMenu | undefined;
  /** Marks the avatar current for the whole settings page, which it now owns. */
  accountActive?: boolean;
  onToggleNotifications?: () => void;
  notificationsOpen?: boolean;
  identity?: QuickNavIdentity | null;
  onReturnHome: () => void;
}

/** The fixed-width column the rail sits in. */
export function QuickNavRailContainer({
  onOpenAccount,
  onOpenAccountShortcut,
  resolveAccountMenu,
  accountActive = false,
  onToggleNotifications,
  notificationsOpen,
  identity = null,
  onReturnHome,
  ...railProps
}: QuickNavRailContainerProps) {
  return (
    <div className="quick-nav-rail-container">
      <QuickNavBrand onReturnHome={onReturnHome} />
      <NavSurface className="quick-nav-rail-surface">
        <QuickNavRailBase
          {...railProps}
          footer={
            // Always rendered: the bell lives here too, so gating the footer hides it.
            <div className="quick-nav-rail-footer">
              <QuickNavRailNotifications
                onToggle={onToggleNotifications}
                open={notificationsOpen}
              />
              {onOpenAccount && (
                <QuickNavRailAccount
                  onOpenSettings={onOpenAccount}
                  onOpenShortcut={onOpenAccountShortcut ?? onOpenAccount}
                  resolveMenu={resolveAccountMenu}
                  identity={identity}
                  active={accountActive}
                />
              )}
            </div>
          }
        />
      </NavSurface>
    </div>
  );
}
