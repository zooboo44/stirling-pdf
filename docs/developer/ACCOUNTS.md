# Accounts, sign-in, audit and shared spaces

Specification for the `:accounts` module. This is an original design. Work only from this
document and the code in this repository. Do not consult, fetch or imitate Stirling-PDF's
separately licensed directories, their documentation, or their UI. Everything here is available
to every install: there are no licence keys, seat counts, tiers or usage quotas.

## Backend: `app/accounts`, package `stirling.software.accounts`

Active only when `security.enableLogin` is true. With it false the app stays open, as today.

| Package | Owner | Contents |
| --- | --- | --- |
| `core` | foundation | entities, repositories, `CurrentAccount`, `AccountEvent`, module config |
| `web` | foundation | security filter chain, sign-in, setup, account and admin endpoints |
| `keys` | foundation | API keys and the in-process loopback credential |
| `sso` | sso | OpenID Connect sign-in |
| `audit` | audit | event listener, storage, query and CSV export |
| `spaces` | spaces | shared file spaces |

### Data

- `Account`: id (UUID), username (unique, compared case-insensitively), displayName, email,
  passwordHash (nullable for SSO-only), role `ADMIN` or `MEMBER`, enabled, mustChangePassword,
  failedAttempts, lockedUntil, createdAt, lastSignInAt.
- `ExternalIdentity`: provider + subject (unique together), account.
- `ApiKey`: id, account, label, prefix, SHA-256 hash, createdAt, lastUsedAt, expiresAt.
- `AuditRecord`: id, at, actor, action, target, outcome, clientIp, details (JSON).
- `Space`, `SpaceMember` (`VIEWER`, `EDITOR`, `OWNER`), `SpaceFile`.

There is never a limit on the number of accounts, keys, spaces or members.

### Security rules

- Session cookie sign-in: HttpOnly, SameSite=Lax, Secure on HTTPS, session id changed at sign-in.
- CSRF protection on state-changing cookie requests (`XSRF-TOKEN` cookie, `X-XSRF-TOKEN` header).
  API-key requests are stateless and exempt.
- Passwords: Spring's delegating encoder, 12 characters minimum, 128 maximum.
- Lockout follows `security.loginAttemptCount` and `security.loginResetTimeMinutes`. Anyone who knows
  a username can lock its account, so the lock is short. See [Locked out](#locked-out).
- `accounts/session` and `accounts/setup` take only JSON of at most 16 KB with a `Content-Length`
  (415, 411, 413), and the CSRF token is read from its header only. Otherwise the server would store
  a stranger's upload on disk before refusing it. For the same reason multipart bodies are refused
  (415) everywhere but on `POST`, `PUT` and `PATCH` under `/api/`.
- Unknown user, wrong password, disabled and locked accounts all return the same 401 body, and an
  unknown user still costs one hash check.
- API keys are shown once at creation; only the hash is stored. Header: `X-API-KEY`. A key acts as its
  owner, except that creating keys and changing accounts or linked identities needs a browser session
  (403 `session_required`). When an administrator resets a password, the account's keys are deleted,
  and no key works while a new password has to be chosen.
- Loopback calls (`InternalApiClient`) use a random credential held in memory per account and
  accepted only from a loopback address. It is never persisted or returned by an endpoint.
- First run: with no accounts and no `security.initialLogin`, the server logs a one-time setup
  code and `/api/v1/accounts/setup` requires it. Setup is closed once any account exists.
- The last enabled administrator cannot be demoted, disabled or deleted.
- Everything needs authentication except static assets, the sign-in and setup endpoints, the
  public app config, the health check, and the two endpoints a phone calls after scanning a QR code
  (`mobile-scanner/validate-session/{id}` and `mobile-scanner/upload/{id}`).

### Behind a reverse proxy

`X-Forwarded-*` and `Forwarded` count only when a proxy listed in `security.trustedProxies` sent
them. The list holds addresses and CIDR ranges. Empty means every loopback and private address, which
suits a proxy on the same machine, network or Docker host; if other people can reach the server from
such an address without the proxy, list the proxy alone. `none` trusts nobody. The log
warns once when an unlisted address sends these headers. The client address is
the last one in `X-Forwarded-For` that is not itself a trusted proxy. The proxy must set
`X-Forwarded-Proto` and `X-Forwarded-Host` itself, or it passes on whatever the client sent.

### Locked out

A lock ends by itself after `security.loginResetTimeMinutes`. Another administrator can end it sooner
by resetting the password. With nobody left who can sign in, set `security.loginAttemptCount: -1` and
restart: locks are then ignored. Set it back afterwards.

### Endpoints (JSON)

| Method and path | Access |
| --- | --- |
| `GET /api/v1/accounts/status` -> `{setupRequired, passwordSignIn, providers:[{id,label}]}` | public |
| `POST /api/v1/accounts/setup` `{code, username, password}` | public, one time |
| `POST /api/v1/accounts/session` `{username, password}` / `DELETE` | public / signed in |
| `GET /api/v1/accounts/me`, `PATCH`, `POST /me/password` | signed in |
| `GET/POST /api/v1/accounts/me/keys`, `DELETE /me/keys/{id}` | signed in |
| `GET/POST /api/v1/accounts/users`, `PATCH/DELETE /users/{id}`, `POST /users/{id}/password` | admin |
| `GET /api/v1/accounts/audit?from&to&actor&action&page&size`, `GET /audit.csv` | admin |
| `GET/POST /api/v1/spaces`, `PATCH/DELETE /{id}`, `PUT/DELETE /{id}/members/{accountId}` | by membership |
| `GET/POST /api/v1/spaces/{id}/files`, `GET/DELETE /files/{fileId}` | by membership |
| `GET /oauth2/authorization/{provider}` | public |

### Rules for each area

- **SSO** uses `spring-boot-starter-oauth2-client` and the existing `security.oauth2` settings.
  Match on provider + subject only. Never attach a sign-in to an existing local account because
  the username or email matches; an administrator links identities. Honour `autoCreateUser` and
  `blockRegistration`, and create accounts only for people `allowedEmailDomains` admits.
- **Audit** listens for `AccountEvent` and records successful and failed sign-ins, account and key
  changes, space changes, and tool requests (path, status, duration). Never record passwords, keys,
  tokens, file contents or form values. CSV cells must be safe to open in a spreadsheet.
- **Spaces** store files under the configured storage directory using generated names. Names from
  users are display text only. A non-member gets 404, not 403. Downloads are attachments.

## Frontend: `frontend/src/editor/core`

- `accounts/` holds the API client, session context, sign-in and setup screens, and the account,
  people, audit and spaces settings pages. Built from the existing `@editor/ui` components, theme
  tokens and icons, with original layout and copy.
- `auth/UseSession.tsx` reads the session context, and `configNavSections.tsx` adds the pages.
  Admin pages show only to administrators.
- All text goes through `t(key, fallback)` with keys under `accounts.*`.

## Spaces

There is no limit on spaces, members or files. One upload may be as large as the server's multipart
limit. Everyone may create a space; administrators have no access to a space they are not in.

| Method and path under `/api/v1/spaces` | Role | Answer |
| --- | --- | --- |
| `GET` | any account | array of spaces the caller belongs to |
| `POST` `{name}` | any account | 201, the space; the caller owns it |
| `PATCH /{id}` `{name}` | `OWNER` | the space |
| `DELETE /{id}` | `OWNER` | 204; deletes its files too |
| `POST /{id}/members` `{username, role}` | `OWNER` | 201, the member |
| `PUT /{id}/members/{accountId}` `{role}` | `OWNER` | the member, added if new |
| `DELETE /{id}/members/{accountId}` | `OWNER`, or any member for themselves | 204 |
| `GET /{id}/files` | `VIEWER` | array of files, newest first |
| `POST /{id}/files`, multipart field `file` | `EDITOR` | 201, the file |
| `GET /{id}/files/{fileId}` | `VIEWER` | the contents, always as an attachment |
| `DELETE /{id}/files/{fileId}` | `EDITOR` | 204 |

- Space: `{id, name, role, createdAt, members: [member]}`, where `role` is the caller's own.
- Member: `{accountId, username, displayName, role}`. File: `{id, name, size, uploadedBy, uploadedAt}`.
- Error codes: `not_found` (404, also for a non-member), `space_role_too_low` (403),
  `account_unknown` (404, no enabled account has exactly that username), `already_member` (409),
  `last_owner` (409), `storage_disabled` (403, `storage.enabled` is false).

A username must match in full, ignoring case. An owner can therefore learn whether a name they
already know exists, but cannot search or list accounts.

**Deleted accounts.** When a space's only owner is deleted, the most senior remaining member becomes
its owner: enabled accounts first, then the highest role, then the longest membership. A space is
deleted only if nobody else is in it. Files stay in their space when their uploader is deleted.

**Storage.** Contents are kept in `spaces/` under `storage.local.basePath`, as
`files/<uuid>`; back that folder up together with the database. An upload is written to `incoming/`, then moved in the transaction that records it. Every six hours a sweep
deletes uploads abandoned for a day and moves files that no record refers to into `orphaned/`. They
are deleted a week later, or moved back if their record reappears.

## Setting up SSO

Set `security.enableLogin` and `security.oauth2.enabled` to true, then fill in one or more
providers and restart. A provider with incomplete settings is skipped and named in the log.

| Provider | Settings under `security.oauth2` | Id |
| --- | --- | --- |
| Any OpenID Connect provider | `issuer`, `clientId`, `clientSecret`, `provider` | `provider` in lower case, or `oidc` |
| Keycloak | `client.keycloak.issuer`, `.clientId`, `.clientSecret` | `keycloak` |
| Google | `client.google.clientId`, `.clientSecret` | `google` |
| GitHub | `client.github.clientId`, `.clientSecret` | `github` |

- Register `<public address>/login/oauth2/code/<id>` with the provider as the redirect address. Set
  `redirectBaseUrl` if a proxy hides the public host, HTTPS or path.
- `issuer` must match the provider's metadata exactly, including any final slash. ID tokens must be
  signed with RS256. The issuer is contacted at the first sign-in, not at startup.
- `useAsUsername` names an account when it is created; later changes at the provider do not rename
  it. Spaces become dots. GitHub supplies `email` only for people who made theirs public.
- `allowedEmailDomains` limits who gets an account by signing in to people whose verified address is
  in one of the listed domains (GitHub: the public address). Empty admits everyone a private provider
  signs in, but nobody new from Google or GitHub, where anyone can have an account. `['*']` admits
  everyone.
- With `useAsUsername: email`, the provider must send `email_verified: true`. Entra ID and AD FS do
  not send that claim; use `preferred_username` or `upn` with them.
- With `autoCreateUser` off or `blockRegistration` on, only linked identities can sign in.
- `loginMethod: oauth2` turns passwords off. Before setting it, sign in through the provider and make
  that account an administrator, or link an identity to an existing one.

Identities are stored by issuer and subject, so changing `issuer` detaches them. To link one, an
administrator sends `POST /api/v1/accounts/users/{id}/identities` with `{provider, subject}`; the
subject of a refused sign-in is in its audit details. For GitHub it is the numeric user id. `GET`
lists identities and `DELETE .../identities/{identityId}` removes one and ends the account's sessions.

A sign-in returns to the app root. A refusal returns to `/login?error=<code>`, with a code from
`SsoError`. For a refusal that gives no clear reason, `debugLogging` writes claims to the log; turn it
off afterwards.

## Audit log

Two kinds of record go into `audit_records`:

- Every `AccountEvent`, once its transaction commits. A failure is recorded even if the transaction
  rolls back. Publishing an event is all a new feature has to do.
- `tool.request`, for each POST, PUT, PATCH or DELETE to a route under the areas listed in
  `ToolRoutes`. The target is the route declared by the controller, never the path that was sent.
  The details are `method`, `status`, `durationMs` and `via` (`session`, `key`, `internal` or
  `none`). Requests refused by security count; requests that match no route do not. A tool started
  as a background job (`async=true`) is recorded when the job is accepted, not when it ends.

Event targets and details must never hold secrets, form values or file names: they are stored as
given. The target of `space.file_*` events is the file's id.

Records are written by one background thread from a bounded queue, so storing them cannot slow down
or fail a request. They appear a moment later, and a crash loses those still queued; a normal
shutdown stores them first. Records that could not be stored are counted in an
`audit.records_lost` record.

`GET /api/v1/accounts/audit` answers `{items, page, size, total}`, newest first, with pages counted
from 0 and at most 200 records each. `from` (inclusive) and `to` (exclusive) are ISO-8601 instants,
`actor` is a whole username in any case, and `action` a whole action name. `/audit.csv` takes the
same filters and returns every match.

`security.auditRetentionDays` (default 90) sets how long records are kept; 0 keeps them forever. The
cleanup runs shortly after startup and then daily. The older `premium.enterpriseFeatures.audit`
settings have no effect on this log.
