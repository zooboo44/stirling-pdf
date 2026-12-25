# Security Policy

## Reporting a vulnerability

Please do not put the details in a public issue. Use
[Report a vulnerability](https://github.com/zooboo44/stirling-pdf/security/advisories/new) on this repository. If that page is
not available, open an issue that only asks for a private way to get in touch.

Include:

- what the problem is and what someone could do with it
- the steps to reproduce it, against the latest version
- the settings that matter, such as whether sign-in or SSO is on

There is no bug bounty.

This is a fork of Stirling PDF. Problems in code that Stirling PDF also ships are worth reporting
to that project too, under its own security policy.

## Supported versions

Only the latest version gets security fixes.

## Running it safely

- Keep `security.enableLogin` on for any server that other people can reach.
- Put the server behind HTTPS.
- Back up `/configs` and `/storage`, and keep them readable only by the server.
- Update regularly.
