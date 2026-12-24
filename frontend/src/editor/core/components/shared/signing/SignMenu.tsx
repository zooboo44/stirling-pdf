import { useTranslation } from "react-i18next";
import { Dropdown, type DropdownTriggerProps } from "@editor/ui/Dropdown";
import type { QuickNavToolReasons } from "@editor/contexts/QuickNavHostContext";
import type { ToolId } from "@editor/types/toolId";
import { SignMenuPersonalSection } from "@editor/components/shared/signing/SignMenuPersonalSection";
import "@editor/components/shared/signing/signing.css";

interface SignMenuProps {
  children: DropdownTriggerProps["children"];
  opened: boolean;
  onClose: () => void;
  onSelect: (tool: ToolId) => void;
  reasons: QuickNavToolReasons;
  /** Entries the hide-unavailable-tools setting leaves out. */
  hidden?: ToolId[];
}

const NO_HIDDEN: ToolId[] = [];

/** The global rail cannot depend on either app's file, authentication or Mantine providers. */
export function SignMenu({
  children,
  opened,
  onClose,
  onSelect,
  reasons,
  hidden = NO_HIDDEN,
}: SignMenuProps) {
  const { t } = useTranslation();
  const selectTool = (tool: ToolId) => {
    onClose();
    onSelect(tool);
  };

  return (
    <Dropdown.Root
      open={opened}
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      align="start"
    >
      <Dropdown.Trigger popupRole="dialog">{children}</Dropdown.Trigger>
      <Dropdown.Menu
        className="sign-menu"
        width="min(400px, calc(100vw - 24px))"
        autoFocus
        role="dialog"
        ariaLabel={t("signMenu.title", "Sign")}
        placement="side"
      >
        <SignMenuPersonalSection
          reasons={reasons}
          hidden={hidden}
          onSelectTool={selectTool}
        />
      </Dropdown.Menu>
    </Dropdown.Root>
  );
}
