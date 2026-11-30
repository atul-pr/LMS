FROM node:22-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
ARG API_URL=""
RUN if [ -n "$API_URL" ]; then \
      node -e "const fs=require('fs'); fs.writeFileSync('src/environments/environment.ts', 'export const environment = { production: true, apiUrl: ' + JSON.stringify(process.argv[1]) + ' };\n');" "$API_URL"; \
    fi \
 && npm run build -- --configuration production

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/truedue/browser /usr/share/nginx/html
EXPOSE 80
HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=3 \
  CMD wget -qO- http://localhost:80/ || exit 1
