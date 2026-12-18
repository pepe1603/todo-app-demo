# Flujo completo de la API: de un registro a una tarea completada

Este documento muestra **una ejecución real** de la API de tareas (To-Do) con un usuario de prueba, `ana@test.dev`. Cada bloque de código es la salida literal de una ejecución con `curl` contra la API, con las consultas a PostgreSQL y Redis que prueban qué cambió. Solo se recortaron los JWT.

## Qué es este proyecto

- **API:** Spring Boot 4 + Java 21, con autenticación JWT, PostgreSQL (migraciones con Flyway), Redis para códigos temporales y envío de correo por SMTP.
- **Web:** Angular 21, desplegada en Vercel.
- Cada usuario solo puede ver y modificar **sus** tareas.

## Dónde vive cada dato

- **PostgreSQL** guarda lo que debe durar: usuarios (`users`), tareas (`tasks`) y la vista `v_task_details`. El esquema lo crea Flyway (V1 y V2) y Hibernate solo lo valida.
- **Redis** guarda lo que debe caducar: códigos OTP (5 min), códigos de recuperación (15 min), `resetToken` (10 min) y el marcador anti-spam. Todo con TTL, así que se limpia solo.

## Ciclo de vida del usuario

1. **Registro:** existe en PostgreSQL con `is_verified = false`. No puede iniciar sesión.
2. **Verificación:** al enviar el OTP correcto pasa a `is_verified = true` y recibe su primer JWT.
3. **Uso normal:** login → JWT de 15 minutos → peticiones con `Authorization: Bearer`.

## Estados de una tarea

Una tarea nace `PENDING`. Las transiciones válidas (`TaskStatusTransition`) son:

- `PENDING` → `IN_PROGRESS` o `CANCELLED`
- `IN_PROGRESS` → `COMPLETED`, `PENDING` o `CANCELLED`
- `COMPLETED` → ninguna (estado final)
- `CANCELLED` → `PENDING` (reabrir)

## Diagrama de secuencia (entorno local)

```mermaid
sequenceDiagram
    autonumber
    actor U as Ana (cliente / curl)
    participant API as API Spring Boot
    participant PG as PostgreSQL
    participant R as Redis
    participant M as Mailpit (SMTP)

    U->>API: POST /api/auth/register
    API->>PG: INSERT users (is_verified=false, BCrypt)
    API->>R: SET otp:email (TTL 5 min)
    API->>M: correo con el OTP
    U->>M: lee el OTP
    U->>API: POST /api/auth/verify (OTP)
    API->>R: valida y borra el OTP
    API->>PG: UPDATE users SET is_verified=true
    API-->>U: JWT
    U->>API: POST /api/tasks (Bearer JWT)
    API->>API: JwtAuthenticationFilter valida el token
    API->>PG: INSERT tasks (user_id de Ana)
    U->>API: PATCH /api/tasks/{id}/status
    API->>API: TaskStatusTransition.canTransitionTo
    API->>PG: UPDATE tasks (o 400 si no es válida)
    U->>API: POST /api/auth/forgot-password
    API->>R: SET reset:code (TTL 15 min)
    API->>M: correo con el código
    U->>API: POST /api/auth/verify-reset-code
    API->>R: GETDEL reset:code, SET reset:token (TTL 10 min)
    API-->>U: resetToken
    U->>API: POST /api/auth/reset-password (resetToken)
    API->>R: GETDEL reset:token
    API->>PG: UPDATE users SET password (BCrypt)
```

## La ejecución, paso a paso

## a) REGISTRO ana@test.dev

**Qué pasa:** la API recibe nombre, email y contraseña. Guarda al usuario con `is_verified = false` y la contraseña **cifrada con BCrypt** (el prefijo `$2a$10$` lo delata; nunca se guarda en claro). Genera un código de 6 dígitos y lo guarda en **Redis** con una vida de 5 minutos (`ttl=299s`). Luego envía el correo.

**Quién lo atiende:** `AuthController.register` → `AuthService.register` → `UserRepository.save` (PostgreSQL) + `OtpService.generateOtp` (Redis) + `OtpEmailService.sendOtpEmail` (SMTP).

```text
$ curl -i -X POST http://localhost:9090/api/auth/register -H 'Content-Type: application/json' -d '{"fullName": "Ana Pérez", "email": "ana@test.dev", "password": "Secreto123"}'
HTTP 200
{"message":"Usuario creado. Por favor verifica tu cuenta con el código enviado a tu email.","userId":3,"email":"ana@test.dev"}
PG> select id,email,is_verified,verified_at,created_at,left(password,7) as pw_prefix from users
     {'id': 3, 'email': 'ana@test.dev', 'is_verified': False, 'verified_at': None, 'created_at': datetime.datetime(2026, 12, 18, 8, 3, 5, 265109), 'pw_prefix': '$2a$10$'}
REDIS> SCAN *
     otp:ana@test.dev  ttl=299s  value=775703
```


## b) OTP en Mailpit

**Qué pasa:** en local no se envía un correo real: la API habla con **Mailpit**, un buzón falso. Lo consultamos por su API (`:8025`) para leer el código, igual que lo haría una persona en su bandeja de entrada. En producción este mismo paso lo hace Resend.

```text
MAILPIT> para ana@test.dev | asunto: Código de verificación - TechnoPartner
     texto: Tu código de verificación es: 775703 Este código expirará en 5 minutos. Si no solicitaste este código, por favor ignora este mensaje.
OTP leído: 775703
```


## c) VERIFICAR OTP -> JWT

**Qué pasa:** se envía el código. Si coincide con el de Redis, el usuario pasa a `is_verified = true` (con fecha en `verified_at`), el código se borra de Redis (un solo uso) y la API entrega un **JWT**.

**Quién lo atiende:** `AuthController.verify` → `AuthService.verifyOtp` → `OtpService.validateOtp` (máximo 3 intentos) → `JwtUtils.generateToken`.

```text
$ curl -i -X POST http://localhost:9090/api/auth/verify -H 'Content-Type: application/json' -d '{"email": "ana@test.dev", "otp": "775703"}'
HTTP 200
{"token":"<JWT recortado>","type":"Bearer","userId":3,"email":"ana@test.dev","fullName":"Ana Pérez"}
JWT (recortado): eyJhbGciOiJIU……
PG> select id,email,is_verified,verified_at from users where email='ana@test.dev'
     {'id': 3, 'email': 'ana@test.dev', 'is_verified': True, 'verified_at': datetime.datetime(2026, 12, 18, 8, 3, 10, 65749)}
REDIS> SCAN *
     (sin claves)
```


## d) LOGIN

**Qué pasa:** con la cuenta verificada, el login comprueba email y contraseña (BCrypt) y devuelve un JWT nuevo. Una cuenta sin verificar recibe un error y no puede entrar.

**Quién lo atiende:** `AuthService.login` → `AuthenticationManager` (`DaoAuthenticationProvider` + `BCryptPasswordEncoder`) → `JwtUtils`.

```text
$ curl -i -X POST http://localhost:9090/api/auth/login -H 'Content-Type: application/json' -d '{"email": "ana@test.dev", "password": "Secreto123"}'
HTTP 200
{"token":"<JWT recortado>","type":"Bearer","userId":3,"email":"ana@test.dev","fullName":"Ana Pérez"}
```


## e) CREAR 2 TAREAS

**Qué pasa:** cada petición lleva `Authorization: Bearer <JWT>`. `JwtAuthenticationFilter` valida la firma y la caducidad (15 min) y deja al usuario identificado. La tarea se guarda en PostgreSQL ligada al `user_id` del dueño, con estado inicial `PENDING`.

**Quién lo atiende:** `TaskController.createTask` → `TaskService.createTask` → `TaskRepository`.

```text
$ curl -i -X POST http://localhost:9090/api/tasks -H 'Authorization: Bearer <JWT>' -H 'Content-Type: application/json' -d '{"title": "Preparar demo", "description": "Para el portfolio", "dueDate": "2026-12-30T10:00:00"}'
HTTP 200
{"completedAt":null,"createdAt":"2026-12-18T08:03:11.08474527","description":"Para el portfolio","dueDate":"2026-12-30T10:00:00","id":3,"status":"PENDING","title":"Preparar demo"}

$ curl -i -X POST http://localhost:9090/api/tasks -H 'Authorization: Bearer <JWT>' -H 'Content-Type: application/json' -d '{"title": "Revisar CORS", "description": "Antes del deploy"}'
HTTP 200
{"completedAt":null,"createdAt":"2026-12-18T08:03:11.441014838","description":"Antes del deploy","dueDate":null,"id":4,"status":"PENDING","title":"Revisar CORS"}
PG> select id,title,status,user_id,due_date from tasks order by id
     {'id': 3, 'title': 'Preparar demo', 'status': 'PENDING', 'user_id': 3, 'due_date': datetime.datetime(2026, 12, 30, 10, 0)}
     {'id': 4, 'title': 'Revisar CORS', 'status': 'PENDING', 'user_id': 3, 'due_date': None}
```


## e2) DOS TAREAS CON FECHA (próxima y vencida) para la vista

Dos tareas más, una con fecha próxima y otra ya vencida, para ver cómo las usa la vista del paso (i).

```text
PG> select id,title,status,due_date from tasks order by id
     {'id': 3, 'title': 'Preparar demo', 'status': 'PENDING', 'due_date': datetime.datetime(2026, 12, 30, 10, 0)}
     {'id': 4, 'title': 'Revisar CORS', 'status': 'PENDING', 'due_date': None}
     {'id': 5, 'title': 'Entregar CV', 'status': 'PENDING', 'due_date': datetime.datetime(2026, 12, 20, 9, 0)}
     {'id': 6, 'title': 'Pagar dominio', 'status': 'PENDING', 'due_date': datetime.datetime(2026, 12, 10, 9, 0)}
```


## f) LISTAR

**Qué pasa:** `GET /api/tasks` devuelve solo las tareas del usuario del token, no las de otros.

**Quién lo atiende:** `TaskController.getTasks` → `TaskService.getTasks`.

```text
$ curl -i -X GET http://localhost:9090/api/tasks -H 'Authorization: Bearer <JWT>'
HTTP 200
[{"completedAt":null,"createdAt":"2026-12-18T08:03:11.084745","description":"Para el portfolio","dueDate":"2026-12-30T10:00:00","id":3,"status":"PENDING","title":"Preparar demo"},{"completedAt":null,"createdAt":"2026-12-18T08:03:11.441015","description":"Antes del deploy","dueDate":null,"id":4,"status":"PENDING","title":"Revisar CORS"},{"completedAt":null,"createdAt":"2026-12-18T08:03:11.884375","description":null,"dueDate":"2026-12-20T09:00:00","id":5,"status":"PENDING","title":"Entregar CV"},{"completedAt":null,"createdAt":"2026-12-18T08:03:12.243853","description":null,"dueDate":"2026-12-10
```


## g) CAMBIAR ESTADO (válido y no válido)

**Qué pasa:** el estado no se puede cambiar libremente. `TaskStatusTransition` define las transiciones válidas y `TaskService.changeStatus` las comprueba. Aquí `PENDING → IN_PROGRESS → COMPLETED` es válido; `COMPLETED → PENDING` se rechaza con **HTTP 400** y la tarea no cambia en PostgreSQL. Al completar se rellena `completed_at`.

```text
$ curl -i -X PATCH http://localhost:9090/api/tasks/3/status?status=IN_PROGRESS -H 'Authorization: Bearer <JWT>'
HTTP 200
{"completedAt":null,"createdAt":"2026-12-18T08:03:11.084745","description":"Para el portfolio","dueDate":"2026-12-30T10:00:00","id":3,"status":"IN_PROGRESS","title":"Preparar demo"}
PG> select id,status,completed_at from tasks where id=%s
     {'id': 3, 'status': 'IN_PROGRESS', 'completed_at': None}

--- transición VÁLIDA IN_PROGRESS -> COMPLETED (arriba otra válida PENDING -> IN_PROGRESS); ahora una NO válida COMPLETED -> PENDING

$ curl -i -X PATCH http://localhost:9090/api/tasks/3/status?status=COMPLETED -H 'Authorization: Bearer <JWT>'
HTTP 200
{"completedAt":"2026-12-18T08:03:13.752399911","createdAt":"2026-12-18T08:03:11.084745","description":"Para el portfolio","dueDate":"2026-12-30T10:00:00","id":3,"status":"COMPLETED","title":"Preparar demo"}
PG> select id,status,completed_at from tasks where id=%s
     {'id': 3, 'status': 'COMPLETED', 'completed_at': datetime.datetime(2026, 12, 18, 8, 3, 13, 752400)}

$ curl -i -X PATCH http://localhost:9090/api/tasks/3/status?status=PENDING -H 'Authorization: Bearer <JWT>'
HTTP 400
{"message":"No se puede hacer la transición de 'Completada' a 'Pendiente'","status":400,"timestamp":"2026-12-18T08:03:14.366147841"}
PG> select id,status from tasks where id=%s
     {'id': 3, 'status': 'COMPLETED'}
```


## h) STATS

**Qué pasa:** la API cuenta tareas por estado, las vencidas y el porcentaje de completadas. Fíjate en que **Redis sigue vacío**: las tareas y las estadísticas no usan Redis. La caché de tareas (`CacheConfig`) es en memoria de la propia aplicación.

**Quién lo atiende:** `TaskController.getStats` → `TaskService.getStats`.

```text
$ curl -i -X GET http://localhost:9090/api/tasks/stats -H 'Authorization: Bearer <JWT>'
HTTP 200
{"cancelled":0,"completed":1,"completionRate":25.0,"inProgress":0,"overdue":1,"pending":3,"total":4}
REDIS> SCAN *
     (sin claves)
```


## i) DETALLE desde v_task_details

**Qué pasa:** esta consulta lee de la **vista SQL `v_task_details`** (migración V2), que calcula en la base de datos `days_remaining`, `is_overdue` y `days_overdue`. "Entregar CV" vence en 2 días; "Pagar dominio" lleva 7 días de retraso. Una tarea completada o sin fecha no cuenta como vencida.

**Quién lo atiende:** `TaskDetailController.getAllTaskDetails` → `TaskDetailViewRepository` (entidad `TaskDetailView`).

```text
$ curl -i -X GET http://localhost:9090/api/tasks/details -H 'Authorization: Bearer <JWT>'
HTTP 200
[{"completedAt":"2026-12-18T08:03:13.7524","createdAt":"2026-12-18T08:03:11.084745","daysOverdue":null,"daysRemaining":null,"description":"Para el portfolio","dueDate":"2026-12-30T10:00:00","id":3,"isOverdue":false,"status":"COMPLETED","title":"Preparar demo","userEmail":"ana@test.dev","userFullName":"Ana Pérez","userId":3},{"completedAt":null,"createdAt":"2026-12-18T08:03:11.441015","daysOverdue":null,"daysRemaining":null,"description":"Antes del deploy","dueDate":null,"id":4,"isOverdue":false,"status":"PENDING","title":"Revisar CORS","userEmail":"ana@test.dev","userFullName":"Ana Pérez","use
PG> select id,title,status,user_email,days_remaining,is_overdue,days_overdue from v_task_details order by id
     {'id': 3, 'title': 'Preparar demo', 'status': 'COMPLETED', 'user_email': 'ana@test.dev', 'days_remaining': None, 'is_overdue': False, 'days_overdue': None}
     {'id': 4, 'title': 'Revisar CORS', 'status': 'PENDING', 'user_email': 'ana@test.dev', 'days_remaining': None, 'is_overdue': False, 'days_overdue': None}
     {'id': 5, 'title': 'Entregar CV', 'status': 'PENDING', 'user_email': 'ana@test.dev', 'days_remaining': 2, 'is_overdue': False, 'days_overdue': 0}
     {'id': 6, 'title': 'Pagar dominio', 'status': 'PENDING', 'user_email': 'ana@test.dev', 'days_remaining': -7, 'is_overdue': True, 'days_overdue': 7}
```


## j) OTRO USUARIO (luis) intenta leer la tarea de Ana

**Qué pasa:** Luis (otro usuario, también verificado) intenta modificar la tarea 3, que es de Ana. La API responde **404 "Tarea no encontrada"**, igual que si la tarea no existiera, para no revelar que existe. Su lista de tareas está vacía.

**Quién lo atiende:** `TaskService.getTaskForUser` comprueba que el dueño de la tarea sea el usuario del token.

```text
MAILPIT> para luis@test.dev | asunto: Código de verificación - TechnoPartner
     texto: Tu código de verificación es: 963429 Este código expirará en 5 minutos. Si no solicitaste este código, por favor ignora este mensaje.

$ curl -i -X PUT http://localhost:9090/api/tasks/3 -H 'Authorization: Bearer <JWT>' -H 'Content-Type: application/json' -d '{"title": "hackeada"}'
HTTP 404
{"message":"Tarea no encontrada","status":404,"timestamp":"2026-12-18T08:03:19.633779934"}

$ curl -i -X PATCH http://localhost:9090/api/tasks/3/status?status=CANCELLED -H 'Authorization: Bearer <JWT>'
HTTP 404
{"message":"Tarea no encontrada","status":404,"timestamp":"2026-12-18T08:03:19.987198212"}

$ curl -i -X GET http://localhost:9090/api/tasks -H 'Authorization: Bearer <JWT>'
HTTP 200
[]
```


## k) SIN TOKEN

**Qué pasa:** sin token, o con un token falso, la API responde **401** antes de llegar a ningún controlador. `SecurityConfig` exige autenticación en todo salvo `/api/auth/**`, Swagger y `/actuator/health`.

```text
$ curl -i -X GET http://localhost:9090/api/tasks
HTTP 401


$ curl -i -X GET http://localhost:9090/api/tasks -H 'Authorization: Bearer <JWT>'
HTTP 401
```


## l) RECUPERAR CONTRASEÑA

**Qué pasa:** es un flujo de tres pasos con una pieza clave de seguridad.
1. `forgot-password`: guarda en Redis el código de 8 caracteres (`reset:code:…`, 15 min) y un marcador anti-spam (`reset:rate:…`). La respuesta es la misma exista o no el email, para no revelar quién está registrado.
2. `verify-reset-code`: canjea el código (que se borra) por un **`resetToken`** aleatorio de un solo uso (`reset:token:…`, 10 min).
3. `reset-password`: exige ese `resetToken`, lo consume y cambia la contraseña.

Reusar el mismo `resetToken` devuelve "Token inválido o expirado", y la contraseña vieja deja de funcionar.

**Quién lo atiende:** `AuthService.requestPasswordReset`, `verifyResetCode` y `resetPassword`.

```text
$ curl -i -X POST http://localhost:9090/api/auth/forgot-password -H 'Content-Type: application/json' -d '{"email": "ana@test.dev"}'
HTTP 200
{"message":"Si el email está registrado y verificado, recibirás un código de recuperación","success":true}
REDIS> SCAN *
     reset:code:VKFTF3PM  ttl=900s  value=ana@test.dev
     reset:rate:ana@test.dev  ttl=900s  value=1
MAILPIT> para ana@test.dev | asunto: Recuperación de contraseña - TechnoPartner
     texto: Tu código de recuperación de contraseña es: VKFTF3PM Este código expirará en 15 minutos. Si no solicitaste este código, por favor ignora este mensaje.
Código leído: VKFTF3PM

$ curl -i -X POST http://localhost:9090/api/auth/verify-reset-code -H 'Content-Type: application/json' -d '{"code": "VKFTF3PM"}'
HTTP 200
{"message":"Código verificado correctamente","resetToken":"f4adf748-8233-4202-801e-013a1a158bf7","success":true}
REDIS> SCAN *
     reset:rate:ana@test.dev  ttl=897s  value=1
     reset:token:f4adf748-8233-4202-801e-013a1a158bf7  ttl=600s  value=ana@test.dev

$ curl -i -X POST http://localhost:9090/api/auth/reset-password -H 'Content-Type: application/json' -d '{"resetToken": "f4adf748-8233-4202-801e-013a1a158bf7", "newPassword": "NuevaClave456"}'
HTTP 200
{"message":"Contraseña actualizada correctamente","success":true}
REDIS> SCAN *
     (sin claves)
PG> select id,email,left(password,7) as pw_prefix from users where email='ana@test.dev'
     {'id': 3, 'email': 'ana@test.dev', 'pw_prefix': '$2a$10$'}

--- reusar el mismo resetToken

$ curl -i -X POST http://localhost:9090/api/auth/reset-password -H 'Content-Type: application/json' -d '{"resetToken": "f4adf748-8233-4202-801e-013a1a158bf7", "newPassword": "Hackeo999"}'
HTTP 200
{"message":"Token inválido o expirado","success":false}

--- login con la contraseña vieja y la nueva

$ curl -i -X POST http://localhost:9090/api/auth/login -H 'Content-Type: application/json' -d '{"email": "ana@test.dev", "password": "Secreto123"}'
HTTP 401
{"message":"Credenciales inválidas","status":401,"timestamp":"2026-12-18T08:03:25.129802656"}

$ curl -i -X POST http://localhost:9090/api/auth/login -H 'Content-Type: application/json' -d '{"email": "ana@test.dev", "password": "NuevaClave456"}'
HTTP 200
{"token":"<JWT recortado>","type":"Bearer","userId":3,"email":"ana@test.dev","fullName":"Ana Pérez"}
```


## Y en producción, ¿cómo cambia?

El flujo es el mismo; cambian los servicios y aparecen dos protecciones: **TLS** y **CORS**.

```mermaid
sequenceDiagram
    autonumber
    actor B as Navegador
    participant V as Vercel (Angular)
    participant C as Caddy (VPS, TLS)
    participant A as Contenedor api
    participant PG as Aiven PostgreSQL
    participant R as Upstash Redis
    participant S as Resend (SMTP)

    B->>V: GET https://tu-portfolio.vercel.app
    V-->>B: HTML + JS de Angular (estático)
    B->>C: OPTIONS https://api.pepe1603-dev.com/api/... (preflight CORS, por HTTPS)
    C->>A: HTTP interno, red de Docker
    A-->>B: Access-Control-Allow-Origin solo si el origen está permitido
    B->>C: POST /api/auth/login (HTTPS)
    C->>A: reverse_proxy api:9090
    A->>PG: JDBC con TLS (sslmode=require)
    A->>R: TLS (REDIS_SSL_ENABLED=true)
    A->>S: SMTP 587 con STARTTLS
    A-->>B: JWT (vuelve por Caddy, cifrado)
```

- **Vercel** solo sirve los archivos de Angular. El código de Angular corre en el navegador y llama directamente a la API.
- **TLS (HTTPS):** lo termina **Caddy**, que obtiene y renueva solo el certificado de Let's Encrypt para `api.pepe1603-dev.com`. Entre Caddy y el contenedor `api` el tráfico va sin cifrar, pero dentro de una red interna de Docker: el contenedor no publica ningún puerto al exterior.
- **CORS:** lo aplica el **navegador**, no el servidor. Como Vercel y la API están en dominios distintos, el navegador envía antes una petición `OPTIONS` (preflight). La API responde con `Access-Control-Allow-Origin` solo si el origen figura en `CORS_ALLOWED_ORIGINS` (por ejemplo `https://tu-portfolio.vercel.app`). Si falta, el navegador bloquea la respuesta aunque la API haya funcionado.
- **Servicios gestionados:** PostgreSQL en Aiven (`?sslmode=require`), Redis en Upstash (TLS) y correo con Resend. Sus credenciales viven en el `.env` del VPS, que nunca se sube a Git.

## Problemas de seguridad que se encontraron y corrigieron al preparar este ejemplo

- **Cambio de contraseña sin prueba:** `reset-password` aceptaba solo `email` y `newPassword`, así que cualquiera podía cambiar la contraseña de otro usuario. Ahora exige un `resetToken` de un solo uso.
- **Fuga de datos entre usuarios:** `GET /api/tasks/details/all` devolvía las tareas y emails de todos a cualquier usuario autenticado. Se eliminó.
- **Tareas ajenas:** respondían 401 y confirmaban que la tarea existía; ahora responden 404.
- **Sin token:** Spring devolvía 403; ahora devuelve 401.
- **CORS abierto a cualquier origen** (`*`): ahora usa una lista explícita.
- **Redis con TLS sin verificar el certificado:** ahora se verifica.
- **`JWT_SECRET` con valor por defecto** (`your-secret-key-here`): ahora es obligatorio.
