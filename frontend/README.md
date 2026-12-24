# Frontend

React, TypeScript, Vite and Mantine. Run commands from this folder:

- `npm ci`: install dependencies
- `npm run dev`: dev server on localhost:5173; needs the backend on localhost:8080
- `npm run build`: production build
- `npm test`: unit tests
- `npm run lint`, `npm run typecheck`, `npm run format`

All application code is in `src/editor/core`, imported as `@editor/*`.

## Environment variables

`.env` holds the defaults and is committed, so it must not contain secrets. To override a value on your machine, put it in an uncommitted `.env.local`.

## Docker

See the [Docker README](../docker/README.md).
