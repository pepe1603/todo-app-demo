# Todo App — API

API REST de tareas con registro verificado por email (OTP), JWT con renovación y aislamiento por usuario.
**Spring Boot 4 · Java 21 · PostgreSQL · Redis · Flyway · SMTP**

## Qué hace
- Registro con código OTP por email, login, renovación y cierre de sesión (el JWT se revoca en el servidor).
- Recuperación de contraseña por código de un solo uso.
- Tareas por usuario con estados `PENDING → IN_PROGRESS → COMPLETED / CANCELLED` y estadísticas.
- Cada usuario solo ve y modifica sus tareas (una tarea ajena responde 404).

## Endpoints
| Ruta | Descripción |
|---|---|
| `POST /api/auth/register · verify · resend-otp · login` | Alta y acceso |
| `POST /api/auth/refresh · logout` | Renovar (máx. 3 por sesión) y cerrar sesión |
| `POST /api/auth/forgot-password · verify-reset-code · reset-password` | Recuperación de contraseña |
| `/api/tasks` (+ `/stats`, `/{id}`, `/{id}/status`) | CRUD de tareas y cambio de estado |
| `GET /api/tasks/details` (+ `/status/{s}`, `/overdue`) | Vista con días restantes y vencidas |
| `GET /actuator/health` | Estado del servicio |

Documentación interactiva (OpenAPI): `/swagger-ui.html`, solo si `SPRINGDOC_ENABLED=true`.

## Desarrollo local
Necesitas Java 21, un PostgreSQL, un Redis y un SMTP (por ejemplo Mailpit). Define las variables de `.env.example`
en un `.env` (en esta carpeta o en la superior) o en el entorno, y apunta `URL_DATABASE_POSTGRESQL`,
`DB_USERNAME`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_SSL_ENABLED=false`, `MAIL_*` a tus servicios.

```bash
./mvnw spring-boot:run      # API en http://localhost:9090
./mvnw test                 # tests (usan H2, no necesitan servicios)
```

## Producción (VPS con Docker)
`docker-compose.yml` levanta **Caddy (TLS) + API + PostgreSQL + Redis** en una red interna. Solo Caddy publica puertos (80/443).

1. DNS: registro A de tu dominio de la API (el valor de `API_DOMAIN`) hacia el VPS. Firewall: solo 22, 80 y 443 (**nunca el 9090**: la API toma la IP del cliente de `X-Forwarded-For`).
2. Instala Docker con el plugin compose y clona este repo.
3. `cp .env.example .env` y rellena **todos** los valores (`API_DOMAIN`, contraseñas de Postgres y Redis, `JWT_SECRET` con `openssl rand -base64 48`,
   `MAIL_*`, `CORS_ALLOWED_ORIGINS` con el dominio de Vercel). Si falta una contraseña, `docker compose` se detiene y lo dice.
4. `docker compose up -d --build`
5. Comprueba: `docker compose ps` (todo *healthy*) y `curl https://<API_DOMAIN>/actuator/health`.

Actualizar: `git pull && docker compose up -d --build`. Logs: `docker compose logs -f api`.
Copia de seguridad: `docker compose exec postgres pg_dump -U <POSTGRES_USER> <POSTGRES_DB> > backup.sql`.

**Usuarios dentro de los contenedores:** la API corre como el usuario `app` (uid 10001), con `no-new-privileges` y sin capabilities.
Postgres y Redis arrancan como root solo para preparar sus volúmenes y pasan enseguida a los usuarios `postgres` y `redis`.
Caddy usa la imagen oficial, que corre como root porque escucha en 80/443; es el único contenedor expuesto a Internet.
Comprobación: `docker compose exec api id` y `docker compose top`.

## Seguridad en breve
Contraseñas con BCrypt (6–72 caracteres) · JWT con `jti`, renovación limitada y revocación en Redis · límites de intentos
(registro, login, OTP, reenvío, recuperación) · respuestas que no revelan qué emails existen · CORS por lista · sin credenciales en el código.
