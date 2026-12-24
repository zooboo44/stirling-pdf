import { useAppConfig } from "@editor/contexts/AppConfigContext";

/** The address this server is reached at, for links that leave the page. */
export const useBaseUrl = (): string => {
  const { config } = useAppConfig();
  return config?.baseUrl || window.location.origin;
};
