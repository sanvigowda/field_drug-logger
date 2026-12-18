# Built from the repo root, because the web server's config is in deploy/.
# Stage 1: turn the React source into plain files.
FROM node:24-slim AS build
WORKDIR /src
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend .
RUN npm run build

# Stage 2: Caddy serves those files, and handles HTTPS and /api.
FROM caddy:2
COPY deploy/Caddyfile /etc/caddy/Caddyfile
COPY --from=build /src/dist /srv
