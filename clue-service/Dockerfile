FROM node:24-bookworm-slim
WORKDIR /srv
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --ignore-scripts && mkdir /data && chown node:node /data
COPY src/ src/
USER node
ENV DATA_DIR=/data PORT=8080
EXPOSE 8080
CMD ["node", "src/server.js"]
