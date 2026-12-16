# syntax=docker/dockerfile:1

# ---------- Stage 1: build the static site ----------
FROM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
RUN npm run build

# ---------- Stage 2: serve it with nginx, as a non-root user ----------
# nginx-unprivileged runs as user "nginx" and listens on 8080 (non-root can't bind ports below 1024).
FROM nginxinc/nginx-unprivileged:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /src/dist /usr/share/nginx/html
EXPOSE 8080
