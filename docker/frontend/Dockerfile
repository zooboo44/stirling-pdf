# Stage 1: build
FROM node:25-alpine@sha256:e80397b81fa93888b5f855e8bef37d9b18d3c5eb38b8731fc23d6d878647340f AS build

# Same layout as the repository: the build takes fonts from the server's folder.
WORKDIR /app/frontend

COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci

COPY frontend .
COPY app/core/src/main/resources/static/fonts /app/app/core/src/main/resources/static/fonts

RUN UV_THREADPOOL_SIZE=16 npm run build

# Stage 2: nginx
FROM nginx:alpine@sha256:b0f7830b6bfaa1258f45d94c240ab668ced1b3651c8a222aefe6683447c7bf55

COPY --from=build /app/frontend/dist /usr/share/nginx/html
COPY docker/frontend/nginx.conf /etc/nginx/nginx.conf
COPY docker/frontend/entrypoint.sh /entrypoint.sh

RUN chmod +x /entrypoint.sh

EXPOSE 80

ENV VITE_API_BASE_URL=http://backend:8080

ENTRYPOINT ["/entrypoint.sh"]
