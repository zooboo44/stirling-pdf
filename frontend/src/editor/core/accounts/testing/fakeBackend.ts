import { AxiosError, type AxiosResponse } from "axios";
import apiClient from "@editor/services/apiClient";
import type { Account, AccountsStatus } from "@editor/accounts/api/types";

export interface Call {
  method: string;
  url: string;
  params: unknown;
  body: unknown;
  header: (name: string) => string | undefined;
}

export interface Reply {
  status?: number;
  data?: unknown;
}

type Handler = Reply | ((call: Call) => Reply | Promise<Reply>);

/** Handlers by `METHOD /path`. Anything else answers 404, as an unknown route does. */
export type Routes = Record<string, Handler>;

function parsed(data: unknown): unknown {
  if (typeof data !== "string") return data;
  try {
    return JSON.parse(data);
  } catch {
    return data;
  }
}

/**
 * Answers requests below axios, so the interceptors, the headers they add and the clients under
 * test are the real ones. Returns the live route table and the calls made so far.
 */
export function installBackend(routes: Routes) {
  const calls: Call[] = [];
  apiClient.defaults.adapter = async (config) => {
    const method = (config.method ?? "get").toUpperCase();
    const call: Call = {
      method,
      url: config.url ?? "",
      params: config.params,
      body: parsed(config.data),
      header: (name) => config.headers.get(name)?.toString(),
    };
    calls.push(call);
    const handler = routes[`${method} ${call.url}`] ?? { status: 404 };
    const { status = 200, data = null } =
      typeof handler === "function" ? await handler(call) : handler;
    const response: AxiosResponse = {
      status,
      data,
      statusText: "",
      headers: {},
      config,
    };
    if (status < 400) return response;
    throw new AxiosError(
      `Request failed with status code ${status}`,
      AxiosError.ERR_BAD_REQUEST,
      config,
      null,
      response,
    );
  };
  const made = (route: string) =>
    calls.filter((call) => `${call.method} ${call.url}` === route);
  return { routes, calls, made };
}

export function problem(status: number, code: string): Reply {
  return { status, data: { status, code, detail: `server says ${code}` } };
}

export function anAccount(changes: Partial<Account> = {}): Account {
  return {
    id: "id-ada",
    username: "ada",
    displayName: "Ada Park",
    email: "ada@example.test",
    role: "MEMBER",
    enabled: true,
    locked: false,
    hasPassword: true,
    mustChangePassword: false,
    createdAt: "2026-01-02T03:04:05Z",
    lastSignInAt: null,
    ...changes,
  };
}

export function aStatus(changes: Partial<AccountsStatus> = {}): AccountsStatus {
  return {
    setupRequired: false,
    passwordSignIn: true,
    providers: [],
    ...changes,
  };
}
