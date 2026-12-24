import { useState, useCallback, useMemo } from "react";
import { useToolRegistry } from "@editor/contexts/ToolRegistryContext";
import { usePreferences } from "@editor/contexts/PreferencesContext";
import {
  getAllEndpoints,
  isComingSoonTool,
  type ToolRegistryEntry,
  type ToolRegistry,
} from "@editor/data/toolsTaxonomy";
import { useMultipleEndpointsEnabled } from "@editor/hooks/useEndpointConfig";
import { FileId } from "@editor/types/file";
import { ToolId } from "@editor/types/toolId";
import type { EndpointDisableReason } from "@editor/types/endpointAvailability";

export type ToolDisableCause =
  | "disabledByAdmin"
  | "missingDependency"
  | "unknown";

export interface ToolAvailabilityInfo {
  available: boolean;
  reason?: ToolDisableCause;
}

export type ToolAvailabilityMap = Partial<Record<ToolId, ToolAvailabilityInfo>>;

interface ToolManagementResult {
  selectedTool: ToolRegistryEntry | null;
  toolSelectedFileIds: FileId[];
  toolRegistry: Partial<ToolRegistry>;
  setToolSelectedFileIds: (fileIds: FileId[]) => void;
  getSelectedTool: (toolKey: ToolId | null) => ToolRegistryEntry | null;
  toolAvailability: ToolAvailabilityMap;
}

export const useToolManagement = (): ToolManagementResult => {
  const [toolSelectedFileIds, setToolSelectedFileIds] = useState<FileId[]>([]);

  const { allTools } = useToolRegistry();
  const baseRegistry = allTools;
  const { preferences } = usePreferences();

  const allEndpoints = useMemo(
    () => getAllEndpoints(baseRegistry),
    [baseRegistry],
  );
  const {
    endpointStatus,
    endpointDetails,
    loading: endpointsLoading,
  } = useMultipleEndpointsEnabled(allEndpoints);

  const isToolAvailable = useCallback(
    (toolKey: string): boolean => {
      // Keep tools enabled while endpoint status is loading (optimistic UX)
      if (endpointsLoading) return true;

      const tool = baseRegistry[toolKey as ToolId];
      const endpoints = tool?.endpoints || [];

      if (endpoints.length === 0) return true;

      return endpoints.some(
        (endpoint: string) => endpointStatus[endpoint] !== false,
      );
    },
    [endpointsLoading, endpointStatus, baseRegistry],
  );

  const deriveToolDisableReason = useCallback(
    (toolKey: ToolId): ToolDisableCause => {
      const tool = baseRegistry[toolKey];
      if (!tool) {
        return "unknown";
      }
      const endpoints = tool.endpoints || [];
      const disabledReasons: EndpointDisableReason[] = endpoints
        .filter((endpoint) => endpointStatus[endpoint] === false)
        .map((endpoint) => endpointDetails[endpoint]?.reason ?? "CONFIG");

      if (disabledReasons.some((reason) => reason === "DEPENDENCY")) {
        return "missingDependency";
      }
      if (disabledReasons.some((reason) => reason === "CONFIG")) {
        return "disabledByAdmin";
      }
      if (disabledReasons.length > 0) {
        return "unknown";
      }
      return "unknown";
    },
    [baseRegistry, endpointDetails, endpointStatus],
  );

  const toolAvailability = useMemo(() => {
    if (endpointsLoading) {
      return {};
    }
    const availability: ToolAvailabilityMap = {};
    (Object.keys(baseRegistry) as ToolId[]).forEach((toolKey) => {
      const available = isToolAvailable(toolKey);
      availability[toolKey] = available
        ? { available: true }
        : { available: false, reason: deriveToolDisableReason(toolKey) };
    });
    return availability;
  }, [
    baseRegistry,
    deriveToolDisableReason,
    endpointsLoading,
    isToolAvailable,
  ]);

  const toolRegistry: Partial<ToolRegistry> = useMemo(() => {
    const availableToolRegistry: Partial<ToolRegistry> = {};
    (Object.keys(baseRegistry) as ToolId[]).forEach((toolKey) => {
      const baseTool = baseRegistry[toolKey];
      if (!baseTool) return;
      const availabilityInfo = toolAvailability[toolKey];
      const isAvailable = availabilityInfo
        ? availabilityInfo.available !== false
        : true;

      const isComingSoon = isComingSoonTool(toolKey, baseTool);

      if (preferences.hideUnavailableTools && (!isAvailable || isComingSoon)) {
        return;
      }
      availableToolRegistry[toolKey] = baseTool;
    });
    return availableToolRegistry;
  }, [baseRegistry, preferences.hideUnavailableTools, toolAvailability]);

  const getSelectedTool = useCallback(
    (toolKey: ToolId | null): ToolRegistryEntry | null => {
      return toolKey ? toolRegistry[toolKey] || null : null;
    },
    [toolRegistry],
  );

  return {
    selectedTool: getSelectedTool(null),
    toolSelectedFileIds,
    toolRegistry,
    setToolSelectedFileIds,
    getSelectedTool,
    toolAvailability,
  };
};
