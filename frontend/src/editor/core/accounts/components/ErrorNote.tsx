import type { ReactNode } from "react";
import { Icon } from "@editor/ui/Icon";
import "@editor/accounts/accounts.css";

/** An error beside the thing that failed, announced as soon as it appears. */
export function ErrorNote({ children }: { children?: ReactNode }) {
  if (!children) return null;
  return (
    <div role="alert" className="accounts-error">
      <Icon name="circle-alert" size={16} />
      <span>{children}</span>
    </div>
  );
}
