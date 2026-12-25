// @vitest-environment jsdom
import { act, renderHook } from "@testing-library/react";
import { beforeEach, expect, it, vi } from "vitest";
import { useOneDrivePicker } from "@editor/hooks/useOneDrivePicker";
import { allowConsole } from "@editor/tests/failOnConsole";

const service = vi.hoisted(() => ({
  initialize: vi.fn().mockResolvedValue(undefined),
  pick: vi.fn(),
}));
const appConfig = vi.hoisted(() => ({
  config: {
    microsoftEnabled: true,
    microsoftClientId: "app-id",
    microsoftTenant: "organizations",
  } as Record<string, unknown>,
}));
vi.mock("@editor/contexts/AppConfigContext", () => ({
  useAppConfig: () => appConfig,
}));
vi.mock("@editor/services/oneDrivePickerService", async (importOriginal) => ({
  ...(await importOriginal<
    typeof import("@editor/services/oneDrivePickerService")
  >()),
  getOneDrivePickerService: () => service,
}));

beforeEach(() => {
  service.initialize.mockClear();
  service.pick.mockReset();
});

function renderPicker() {
  const { result } = renderHook(useOneDrivePicker);
  const pick = (options?: Parameters<typeof result.current.openPicker>[0]) =>
    act(() => result.current.openPicker(options));
  return { result, pick };
}

it("prepares sign-in as soon as the server enables OneDrive", () => {
  const { result } = renderPicker();
  expect(result.current.isEnabled).toBe(true);
  expect(service.initialize).toHaveBeenCalledWith({
    clientId: "app-id",
    tenant: "organizations",
    graphUrl: "https://graph.microsoft.com/v1.0",
  });
});

it("narrows the picker to the accepted extensions", async () => {
  const file = new File(["PDF"], "Report.pdf");
  service.pick.mockResolvedValue([file]);
  const { pick } = renderPicker();

  expect(
    await pick({ multiple: false, accept: ".pdf,application/pdf,image/*" }),
  ).toEqual([file]);
  expect(service.pick).toHaveBeenCalledWith(
    expect.objectContaining({ multiple: false, extensions: [".pdf"] }),
  );
});

it("reports a failed pick and recovers on retry", async () => {
  allowConsole.error(/OneDrive picker error/);
  service.pick
    .mockRejectedValueOnce(new Error("AADSTS65001: consent required"))
    .mockResolvedValueOnce([]);
  const { result, pick } = renderPicker();

  expect(await pick()).toEqual([]);
  expect(result.current.error).toBe("AADSTS65001: consent required");

  act(() => result.current.clearError());
  await pick();
  expect(result.current.error).toBeNull();
  expect(result.current.isLoading).toBe(false);
});

it("explains a blocked sign-in window and stays quiet when the user closes it", async () => {
  allowConsole.error(/OneDrive picker error/);
  service.pick
    .mockRejectedValueOnce(
      Object.assign(new Error("popup_window_error: see docs"), {
        errorCode: "popup_window_error",
      }),
    )
    .mockRejectedValueOnce(
      Object.assign(new Error("user_cancelled"), {
        errorCode: "user_cancelled",
      }),
    );
  const { result, pick } = renderPicker();

  await pick();
  expect(result.current.error).toBe("provider.onedrive.errors.popupBlocked");

  act(() => result.current.clearError());
  expect(await pick()).toEqual([]);
  expect(result.current.error).toBeNull();
});

it("says OneDrive cannot be reached when a request fails", async () => {
  allowConsole.error(/OneDrive picker error/);
  service.pick.mockRejectedValue(new TypeError("Failed to fetch"));
  const { result, pick } = renderPicker();

  await pick();

  expect(result.current.error).toBe("provider.onedrive.errors.unreachable");
});
