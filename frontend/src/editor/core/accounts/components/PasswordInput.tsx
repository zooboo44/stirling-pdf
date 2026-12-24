import { forwardRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { ActionIcon } from "@editor/ui/ActionIcon";
import { Icon } from "@editor/ui/Icon";
import { Input, type InputProps } from "@editor/ui/Input";
import "@editor/accounts/accounts.css";

/** A password box that can show what was typed. Takes the id and aria props FormField passes. */
export const PasswordInput = forwardRef<
  HTMLInputElement,
  Omit<InputProps, "type">
>(function PasswordInput(props, ref) {
  const { t } = useTranslation();
  const [visible, setVisible] = useState(false);
  return (
    <span className="accounts-password">
      <Input
        {...props}
        ref={ref}
        type={visible ? "text" : "password"}
        spellCheck={false}
        autoCapitalize="none"
      />
      <ActionIcon
        type="button"
        variant="tertiary"
        accent="neutral"
        size="md"
        aria-label={
          visible
            ? t("accounts.password.hide", "Hide password")
            : t("accounts.password.show", "Show password")
        }
        onClick={() => setVisible((shown) => !shown)}
      >
        <Icon name={visible ? "eye-off" : "eye"} size={16} />
      </ActionIcon>
    </span>
  );
});
