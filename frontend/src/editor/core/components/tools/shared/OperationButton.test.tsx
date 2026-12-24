// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import OperationButton from "@editor/components/tools/shared/OperationButton";

const health = vi.hoisted(() => ({ isOnline: true }));
vi.mock("@editor/hooks/useBackendHealth", () => ({
  useBackendHealth: () => ({ isOnline: health.isOnline }),
}));

describe("OperationButton", () => {
  beforeEach(() => {
    health.isOnline = true;
  });

  it("stays disabled when the server cannot run the tool", () => {
    render(
      <MantineProvider>
        <OperationButton
          onClick={vi.fn()}
          disabledReason="endpointUnavailable"
          submitText="Convert"
          data-testid="run"
        />
      </MantineProvider>,
    );

    expect(screen.getByTestId("run")).toBeDisabled();
  });

  it("blocks running the tool while the backend is offline", () => {
    health.isOnline = false;
    render(
      <MantineProvider>
        <OperationButton
          onClick={vi.fn()}
          submitText="Convert"
          data-testid="run"
        />
      </MantineProvider>,
    );

    expect(screen.getByTestId("run")).toBeDisabled();
  });
});
