import { useCallback, useEffect, useMemo, useState } from "react";
import { type StepType } from "@reactour/tour";
import { useTranslation } from "react-i18next";
import { useLocation, useNavigate } from "react-router-dom";
import { isAuthRoute } from "@editor/constants/routes";
import {
  START_TOUR_EVENT,
  dispatchTourState,
  type StartTourPayload,
  type TourType,
} from "@editor/constants/events";
import { useBypassOnboarding } from "@editor/components/onboarding/useBypassOnboarding";
import OnboardingTour, {
  type AdvanceArgs,
  type CloseArgs,
} from "@editor/components/onboarding/OnboardingTour";
import { createUserStepsConfig } from "@editor/components/onboarding/userStepsConfig";
import { createWhatsNewStepsConfig } from "@editor/components/onboarding/whatsNewStepsConfig";
import { useTourOrchestration } from "@editor/contexts/TourOrchestrationContext";
import { useFilesModalContext } from "@editor/contexts/FilesModalContext";
import "@editor/components/onboarding/OnboardingTour.css";

/** Runs the guided tour another part of the app asks for with START_TOUR_EVENT. */
export default function Onboarding() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const bypassOnboarding = useBypassOnboarding();
  const [tourType, setTourType] = useState<TourType>("whatsnew");
  const [isTourOpen, setIsTourOpen] = useState(false);
  const { openFilesModal, closeFilesModal } = useFilesModalContext();
  const workbench = useTourOrchestration();

  useEffect(() => dispatchTourState(isTourOpen), [isTourOpen]);

  useEffect(() => {
    const handleTourRequest = (event: Event) => {
      const { detail } = event as CustomEvent<StartTourPayload>;
      setTourType(detail?.tourType ?? "whatsnew");
      setIsTourOpen(true);
    };
    window.addEventListener(START_TOUR_EVENT, handleTourRequest);
    return () =>
      window.removeEventListener(START_TOUR_EVENT, handleTourRequest);
  }, []);

  const tourSteps = useMemo<StepType[]>(() => {
    const actions = { ...workbench, openFilesModal, closeFilesModal };
    return Object.values(
      tourType === "tools"
        ? createUserStepsConfig({
            t,
            actions: {
              ...actions,
              openSettingsHelpSection: () => navigate("/settings/help"),
            },
          })
        : createWhatsNewStepsConfig({ t, actions }),
    );
  }, [tourType, t, workbench, navigate, openFilesModal, closeFilesModal]);

  const { restoreWorkbenchState } = workbench;
  const finishTour = useCallback(() => {
    setIsTourOpen(false);
    void restoreWorkbenchState();
  }, [restoreWorkbenchState]);

  const handleAdvanceTour = useCallback(
    ({ setCurrentStep, currentStep, steps, setIsOpen }: AdvanceArgs) => {
      if (!steps) return;
      if (currentStep === steps.length - 1) {
        setIsOpen(false);
        finishTour();
      } else {
        setCurrentStep((s) => (s === steps.length - 1 ? 0 : s + 1));
      }
    },
    [finishTour],
  );

  const handleCloseTour = useCallback(
    ({ setIsOpen }: CloseArgs) => {
      setIsOpen(false);
      finishTour();
    },
    [finishTour],
  );

  if (bypassOnboarding || isAuthRoute(pathname)) return null;

  return (
    <OnboardingTour
      isOpen={isTourOpen}
      tourSteps={tourSteps}
      tourType={tourType}
      isRTL={document.documentElement.dir === "rtl"}
      t={t}
      onAdvance={handleAdvanceTour}
      onClose={handleCloseTour}
    />
  );
}
