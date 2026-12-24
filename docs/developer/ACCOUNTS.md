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
- Lockout follows `security.loginAttemptCount` and `security.loginResetTimeMinutes`.
- Unknown user, wrong password, disabled and locked accounts all return the same 401 body, and an
  unknown user still costs one hash check.
- API keys are shown once at creation; only the hash is stored. Header: `X-API-KEY`.
- Loopback calls (`InternalApiClient`) use a random credential held in memory per account and
  accepted only from a loopback address. It is never persisted or returned by an endpoint.
- First run: with no accounts and no `security.initialLogin`, the server logs a one-time setup
  code and `/api/v1/accounts/setup` requires it. Setup is closed once any account exists.
- The last enabled administrator cannot be demoted, disabled or deleted.
- Everything needs authentication except static assets, the sign-in and setup endpoints, the
  public app config, the health check, and the two endpoints a phone calls after scanning a QR code
  (`mobile-scanner/validate-session/{id}` and `mobile-scanner/upload/{id}`).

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
  `blockRegistration`.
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
