ARG NGINX_TAG=alpine@sha256:2f67b750ab262c5821e067286dd0dc1adaee0ee8418fbe4956e751ac614b668a
FROM nginx/nginx-unprivileged:${NGINX_TAG}

USER root
RUN apk upgrade --no-cache
USER 101

COPY ./devspace /usr/share/nginx/html/

COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80





