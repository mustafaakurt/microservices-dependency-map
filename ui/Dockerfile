# syntax=docker/dockerfile:1.7
# Arayüz imajı (G3). Build context depo köküdür: tip denetimi mock'un okuduğu docs/api-examples/ dosyalarını
# da derler (mock verisi production çıktısına girmez).
# Kullanım: docker build -f ui/Dockerfile -t depmap/ui:dev .
#
# VITE_API_BASE_URL derleme anında gömülür. Varsayılan göreli /api/v1: tarayıcı API'yi arayüzle aynı
# kaynaktan ister, nginx /api/ isteklerini PLATFORM_UPSTREAM'e iletir. Böylece imaja host veya port gömülmez,
# host portu değişince yeniden derleme gerekmez. Platform başka bir adresteyse tam URL build arg olarak verilir
# (o durumda platformun CORS_ALLOWED_ORIGINS'i arayüzün kaynağını içermelidir).

FROM node:22.24.0-alpine3.25 AS build
WORKDIR /src/ui
COPY ui/package.json ui/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY docs/api-examples/ /src/docs/api-examples/
COPY ui/ ./
ARG VITE_API_BASE_URL=/api/v1
ENV VITE_API_BASE_URL=${VITE_API_BASE_URL}
RUN npm run build

FROM nginx:1.30.9-alpine3.24
# nginx imajı templates/*.template dosyalarını açılışta envsubst ile conf.d'ye yazar.
COPY ui/nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /src/ui/dist/ /usr/share/nginx/html/
ENV PLATFORM_UPSTREAM=http://platform:8080
EXPOSE 80
