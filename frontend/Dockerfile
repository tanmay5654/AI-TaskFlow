FROM node:22-alpine
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json* ./
RUN npm install
COPY frontend .
EXPOSE 5173
ENV VITE_BACKEND_URL=http://backend:8080
CMD ["npm","run","dev","--","--host","0.0.0.0"]
