// @vitest-environment jsdom
import { describe, it, expect } from "vitest";
import { cleanup, render } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { NavFooter } from "@editor/components/shared/navFooter/NavFooter";

/** The footer's tooltips need Mantine's theme context. */
function withProviders(ui: React.ReactNode) {
  return <MantineProvider>{ui}</MantineProvider>;
}

function renderFooter() {
  const { container } = render(
    withProviders(<NavFooter displayName="admin" onOpenSettings={() => {}} />),
  );
  return container.querySelector(".nav-footer") as HTMLElement;
}

describe("NavFooter — enter animation", () => {
  it("plays once per page session, not on every remount", () => {
    // The rows are seeded from cache, so they're present at first paint. Every
    // later mount would otherwise replay
    // the fade on content that never changed, which reads as a twitch.
    expect(renderFooter().dataset.animate).toBe("true");
    cleanup();
    expect(renderFooter().dataset.animate).toBeUndefined();
    cleanup();
    expect(renderFooter().dataset.animate).toBeUndefined();
  });
});
