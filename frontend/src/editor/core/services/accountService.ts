import { accountsClient } from "@editor/accounts/api/accountsClient";

export interface AccountData {
  username: string;
}

export const accountService = {
  /** The signed-in account; rejects when nobody is signed in. */
  async getAccountData(): Promise<AccountData> {
    const account = await accountsClient.currentAccount();
    if (!account) throw new Error("Nobody is signed in");
    return { username: account.username };
  },
};
