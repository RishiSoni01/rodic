FROM node:24.12.0-alpine AS build
WORKDIR /app
ARG NPM_REGISTRY=https://registry.npmjs.org
COPY package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --registry="$NPM_REGISTRY" --no-audit --no-fund --fetch-timeout=120000
COPY . .
RUN npm run build
FROM nginx:1.28.0-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
