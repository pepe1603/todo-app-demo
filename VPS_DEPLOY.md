# Guía de despliegue en producción

## Cómo queda todo conectado

```text
Navegador -> Vercel (web Angular, estática)
          -> https://api.pepe1603-dev.com
             -> Caddy (VPS, TLS automático, puertos 80/443)
                -> contenedor api (solo `expose 9090`, red interna de Docker)
                   -> Aiven PostgreSQL (sslmode=require)
                   -> Upstash Redis (TLS)
                   -> Resend (SMTP)
```

Los archivos que lo definen están en `api/`: `docker-compose.yml` (servicios `api` y `caddy`), `Caddyfile` y `Dockerfile`.

> **Aviso:** Docker NO se ha probado en la máquina de desarrollo (allí no hay Docker). La primera vez que despliegues, revisa los logs con atención (`docker compose logs -f api`).

---

## Requisitos previos

- Un VPS con Ubuntu o Debian y acceso SSH.
- Un dominio (aquí `pepe1603-dev.com`) donde puedas crear un registro DNS.
- Base de datos PostgreSQL **ya creada** en Aiven (Flyway crea las tablas, pero no la base de datos).
- Cuenta de Upstash (Redis) y de Resend (correo con un dominio verificado).

---

## Paso 1: DNS

Crea un registro **A** de `api.pepe1603-dev.com` apuntando a la IP pública del VPS. Caddy necesita que el DNS ya apunte allí para conseguir el certificado.

## Paso 2: Firewall (solo 22, 80 y 443)

```bash
ufw allow 22
ufw allow 80
ufw allow 443
ufw enable
```

**No abras nunca el puerto 9090.** La API usa la IP del cliente para los límites de intentos (rate limit). Caddy fija esa IP real en `X-Forwarded-For`; si el 9090 estuviera publicado, un cliente podría falsificar su IP y saltarse los límites. Por eso el compose solo hace `expose` (red interna), no `ports`.

## Paso 3: Instalar Docker y el plugin compose

```bash
apt update && apt upgrade -y
curl -fsSL https://get.docker.com | sh
systemctl enable docker
docker --version
docker compose version
```

## Paso 4: Clonar el repo de la api

```bash
apt install -y git
git clone <URL_DEL_REPO_DE_LA_API> api
cd api
```

## Paso 5: Configurar el `.env`

```bash
cp .env.example .env
nano .env
```

Variables que debes rellenar (los nombres vienen de `.env.example` y `src/main/resources/application.yaml`):

| Variable | Qué poner |
|----------|-----------|
| `URL_DATABASE_POSTGRESQL` | `jdbc:postgresql://HOST:PUERTO/NOMBRE_BD?sslmode=require` (la base debe existir ya en Aiven) |
| `DB_USERNAME`, `DB_PASSWORD` | Credenciales de Aiven |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_USER`, `REDIS_PASSWORD` | Datos de Upstash |
| `REDIS_SSL_ENABLED` | `true` |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_STARTTLS`, `MAIL_AUTH` | `smtp.resend.com`, `587`, `true`, `true` |
| `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | `resend`, tu API key de Resend, remitente de un dominio verificado |
| `JWT_SECRET` | Obligatorio. Genéralo con `openssl rand -base64 48` (se recomienda al menos 64 bytes para HS512; si tu valor es más corto, genera uno más largo) |
| `JWT_ACCESS_TOKEN_EXPIRATION` | Milisegundos de vida de cada token (`900000` = 15 min) |
| `JWT_MAX_SESSION_HOURS` | Duración máxima de una sesión desde el login (por defecto `8`) |
| `JWT_MAX_REFRESHES` | Renovaciones de token permitidas por sesión (por defecto `3`) |
| `CORS_ALLOWED_ORIGINS` | Dominio de Vercel, sin barra final (ver sección de Vercel) |
| `SPRINGDOC_ENABLED` | `false` en producción. Si no lo pones, `docker-compose.yml` ya usa `false` por defecto |

Nunca subas el `.env` a Git.

## Paso 6: Levantar

```bash
docker compose up -d --build
```

## Paso 7: Verificar

```bash
docker compose ps
curl https://api.pepe1603-dev.com/actuator/health
```

- `api` debe quedar en estado **healthy** (el `Dockerfile` tiene un `HEALTHCHECK` a `/actuator/health`; puede tardar hasta ~90 s en el arranque). Caddy no arranca hasta que la api esté healthy.
- El `curl` debe responder `{"groups":["liveness","readiness"],"status":"UP"}`.

---

## Operación diaria

| Tarea | Comando |
|-------|---------|
| Actualizar | `git pull && docker compose up -d --build` |
| Ver logs de la api | `docker compose logs -f api` |
| Ver logs de Caddy | `docker compose logs -f caddy` |
| Reiniciar la api (p. ej. tras editar `.env`) | `docker compose restart api` |
| Parar todo | `docker compose down` |

---

## Web en Vercel

1. En Vercel, **importa el repo de la web** (`web`).
2. No necesitas configurar nada a mano: `web/vercel.json` ya define el build (`npm run build`), la carpeta de salida (`dist/todo-app-web/browser`) y el rewrite a `index.html` (para que recargar `/tasks` no dé 404).
3. Cuando Vercel te dé el dominio (por ejemplo `https://tu-portfolio.vercel.app`), añádelo a `CORS_ALLOWED_ORIGINS` en el `.env` del VPS (varios, separados por coma) y reinicia: `docker compose restart api`.

---

## Problemas comunes

- **Error de CORS en el navegador:** el dominio de Vercel no está en `CORS_ALLOWED_ORIGINS`, o lleva barra final, o no reiniciaste la api tras cambiarlo.
- **Caddy no consigue el certificado:** el registro A todavía no apunta al VPS, o los puertos 80/443 están cerrados. Mira `docker compose logs caddy`.
- **`database "..." does not exist`:** la base de la URL no existe en Aiven. Créala (Flyway no la crea) o corrige el nombre en `URL_DATABASE_POSTGRESQL`.
- **La api no arranca por `JWT_SECRET`:** está vacío o falta; es obligatorio (no tiene valor por defecto).
- **`api` queda `unhealthy` o Caddy no arranca:** revisa `docker compose logs api` (credenciales de BD/Redis, SSL, variables faltantes).
- **429 "Demasiados intentos":** es el rate limit funcionando; espera a que caduque la ventana.
