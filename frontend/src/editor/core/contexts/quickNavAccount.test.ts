import { expect, it } from "vitest";
import {
  EMPTY_QUICK_NAV_ACCOUNT,
  updateQuickNavAccount,
} from "@editor/contexts/quickNavAccount";

const identity = { displayName: "Alice", profilePictureUrl: null };
const alice = updateQuickNavAccount(EMPTY_QUICK_NAV_ACCOUNT, {
  accountId: "alice",
  identity,
});

it("keeps the identity while the next view is still resolving it", () => {
  expect(
    updateQuickNavAccount(alice, { accountId: "alice", identity: undefined }),
  ).toBe(alice);
});

it("does not carry an identity into another account or past sign-out", () => {
  expect(updateQuickNavAccount(alice, { accountId: "bob" }).identity).toBe(
    null,
  );
  expect(updateQuickNavAccount(alice, { accountId: null }).identity).toBe(null);
});
