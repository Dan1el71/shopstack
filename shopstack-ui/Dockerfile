FROM node:26.14-alpine AS build

WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY . .

# Same-origin is the default: the production Nginx below proxies /api/ to the
# core service, so the bundle must not point at localhost. A split deployment can
# set VITE_API_BASE_URL (or the legacy VITE_API_URL) to an absolute origin.
ARG VITE_API_BASE_URL=
ARG VITE_API_URL=
ARG VITE_STRIPE_PUBLISHABLE_KEY
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL
ENV VITE_API_URL=$VITE_API_URL
ENV VITE_STRIPE_PUBLISHABLE_KEY=$VITE_STRIPE_PUBLISHABLE_KEY

RUN npm run build

FROM nginx:1.27-alpine

# The official entrypoint renders the template with envsubst at container start.
# Defaults match the Compose network; Helm overrides them with the release's
# service DNS names.
ENV CORE_UPSTREAM=shopstack-server:8081 \
    PAYMENT_UPSTREAM=payment-service:8082

COPY nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html

# Fail the build on syntax errors instead of at container start. The temporary
# config points at loopback so nginx -t does not need the services to exist.
RUN CORE_UPSTREAM=127.0.0.1:8081 \
    PAYMENT_UPSTREAM=127.0.0.1:8082 \
    envsubst '${CORE_UPSTREAM} ${PAYMENT_UPSTREAM}' \
      < /etc/nginx/templates/default.conf.template > /etc/nginx/conf.d/default.conf \
    && nginx -t

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -qO- http://localhost:8080/health >/dev/null || exit 1

CMD ["nginx", "-g", "daemon off;"]
