import { Modal } from "@mantine/core";
import { useTranslation } from "react-i18next";
import stirlingMark from "@editor/assets/brand/modern-logo/logo512.png";
import styles from "@editor/components/startup/AnalyticsPrompt.module.css";
import { Z_INDEX_ONBOARDING_CARD } from "@editor/styles/zIndex";
import { Button } from "@editor/ui/Button";
import { Icon } from "@editor/ui/Icon";

interface AnalyticsPromptProps {
  error: string | null;
  onChoose: (enabled: boolean) => void;
}

/** Asks an admin whether the server may collect analytics. Has no way out but an answer. */
export function AnalyticsPrompt({ error, onChoose }: AnalyticsPromptProps) {
  const { t } = useTranslation();
  const title = t(
    "analytics.title",
    "Do you want to help make Stirling PDF better?",
  );

  return (
    // Composed rather than the plain <Modal>, because only Modal.Content lands
    // props on the role="dialog" element, which needs an accessible name.
    <Modal.Root
      opened
      onClose={() => {}}
      closeOnClickOutside={false}
      closeOnEscape={false}
      centered
      size="lg"
      radius={20}
      zIndex={Z_INDEX_ONBOARDING_CARD}
      styles={{
        body: { padding: 0, maxHeight: "90vh", overflow: "hidden" },
        content: {
          overflow: "hidden",
          border: "none",
          background: "var(--c-surface)",
          maxHeight: "90vh",
        },
      }}
    >
      <Modal.Overlay />
      <Modal.Content radius={20} aria-label={title}>
        <Modal.Body>
          <div className={styles.card}>
            <header className={styles.header}>
              <img
                src={stirlingMark}
                alt=""
                aria-hidden="true"
                className={styles.brandLogo}
              />
              <span className={styles.wordmark}>Stirling</span>
            </header>
            <div className={styles.divider} />
            <div className={styles.content}>
              <div className={styles.heroPanel}>
                <div className={styles.heroTile}>
                  <Icon name="chart-column" size={30} />
                </div>
              </div>
              <div className={styles.title}>{title}</div>
              <div className={styles.body}>
                {t(
                  "analytics.paragraph1",
                  "Stirling PDF has opt-in analytics to help us improve the product. We do not track any personal information or file contents.",
                )}
                <br />
                {t(
                  "analytics.paragraph2",
                  "Please consider enabling analytics to help Stirling-PDF grow and to allow us to understand our users better.",
                )}
                <div className={styles.learnMore}>
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() =>
                      window.open(
                        "https://docs.stirlingpdf.com/analytics-telemetry/",
                        "_blank",
                      )
                    }
                    rightSection={<Icon name="external-link" size={16} />}
                  >
                    {t("analytics.learnMore", "Learn more about our analytics")}
                  </Button>
                </div>
                {error && <div className={styles.error}>{error}</div>}
              </div>
              <div className={styles.footer}>
                <Button
                  variant="quiet"
                  accent="neutral"
                  onClick={() => onChoose(false)}
                >
                  {t("no", "No")}
                </Button>
                <Button onClick={() => onChoose(true)}>
                  {t("yes", "Yes")}
                </Button>
              </div>
            </div>
          </div>
        </Modal.Body>
      </Modal.Content>
    </Modal.Root>
  );
}
