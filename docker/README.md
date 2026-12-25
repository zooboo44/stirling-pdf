# Docker

Run these from the repository root. Each builds the image from source.

```bash
docker compose -f docker/compose/docker-compose.yml up --build -d             # standard
docker compose -f docker/compose/docker-compose.fat.yml up --build -d         # extra fonts, for servers without internet access
docker compose -f docker/compose/docker-compose.ultra-lite.yml up --build -d  # small, without OCR and Office conversion
```

The app is on http://localhost:8080. Sign-in is on by default. The first start writes a setup code
to the log (`docker logs stirling-pdf`); the page asks for it before it creates the administrator.

## What to keep

| Volume     | Holds                                    |
| ---------- | ---------------------------------------- |
| `/configs` | Settings, accounts and the audit log     |
| `/storage` | Files in shared spaces                   |
| `/customFiles` | Your own logo, texts and shared signatures |
| `/pipeline` | Watched folders and their results       |
| `/logs`    | Server logs                              |

Back up `/configs` and `/storage` together: one refers to the other.

## Folders

- `embedded/`: images that serve the web app and the API from one container
- `backend/`: the API alone
- `frontend/`: the web app alone, behind nginx; set `VITE_API_BASE_URL` to the address of the API.
  For single sign-on, also set `security.oauth2.redirectBaseUrl` to the address people open
- `base/`: the image with Ghostscript, QPDF and the other programs that the others start from
  (they download the copy that the Stirling PDF project publishes; to build your own, pass
  `--build-arg BASE_IMAGE=<your image>`)
- `embedded/compose/`: setups that the tests use

Any setting can be given as an environment variable named after its path, for example
`SECURITY_ENABLELOGIN` for `security.enableLogin`.
