# Shopstack

[English](README.md) · **Español**

Una plataforma de comercio electrónico construida como microservicios: un núcleo Spring Boot
(catálogo, usuarios, carrito, pedidos), un servicio de pagos con Stripe, un servicio de
notificaciones y una tienda en React. Los servicios se comunican por Kafka, persisten en MySQL y
cachean en Redis; el entorno de desarrollo corre detrás de Nginx. Los precios, pedidos y pagos usan
una única moneda, el euro (EUR), y el servidor calcula los totales del checkout.

## Contenido

- [Qué hace](#qué-hace)
- [Arquitectura](#arquitectura)
- [Servicios](#servicios)
- [Moneda y checkout](#moneda-y-checkout)
- [Inicio rápido](#inicio-rápido)
- [Desarrollo local](#desarrollo-local)
- [Imágenes de contenedor](#imágenes-de-contenedor)
- [Despliegue y operación](#despliegue-y-operación)
- [Pruebas](#pruebas)
- [Tecnologías](#tecnologías)
- [Estructura del repositorio](#estructura-del-repositorio)
- [Decisiones de arquitectura](#decisiones-de-arquitectura)
- [Notas de seguridad](#notas-de-seguridad)
- [Limitaciones conocidas](#limitaciones-conocidas)
- [Licencia](#licencia)

## Qué hace

**Tienda**

- Catálogo con categorías, fotos y búsqueda.
- Carrito y checkout con precios calculados en el servidor para clientes autenticados.
- Historial de pedidos, estado de cada pedido y estado del pago, con importes en EUR.
- Devoluciones de pedidos pagados, con aprobación de vendedor/admin y reembolso en Stripe.
- Registro, inicio de sesión y rotación de refresh tokens.
- Traducciones de interfaz en inglés (`ENG`), rumano (`RO`) y ruso (`RU`), además de tema claro/oscuro.

**Vendedores**

- Gestión de productos: crear, editar y borrar los productos propios.
- Fotos y stock de los productos propios.
- Devoluciones de sus productos: aprobar (restaurando stock) o rechazar.

**Plataforma**

- Moneda única EUR de extremo a extremo: catálogo, pedidos, cobros en Stripe y emails.
- Pagos con Stripe e idempotencia por intento.
- Outbox transaccional con claim atómico: los eventos de pago y notificación sobreviven a caídas y
  dos publicadores concurrentes no envían el mismo evento.
- Notificaciones por email vía SMTP (en local es solo un registro).

## Arquitectura

```mermaid
flowchart LR
    UI["Tienda React (Vite)"] --> Nginx["Nginx"]
    Nginx --> Server["shopstack-server :8081"]
    Nginx --> Payment["payment-service :8082"]
    Nginx --> Notify["notification-service :8083"]
    Server --> MySQL[("MySQL")]
    Payment --> MySQL
    Notify --> MySQL
    Server --> Redis[("Redis")]
    Server --> Kafka[("Kafka")]
    Payment --> Kafka
    Kafka --> Notify
    Payment --> Stripe["API de Stripe"]
    Notify --> SMTP["SMTP"]
```

La imagen de producción de la UI es un edge completo: su Nginx sirve la SPA y enruta `/api/` al
servicio núcleo, y el webhook de Stripe y `/payment-api/` al servicio de pagos. Compose mantiene un
Nginx separado para desarrollo, pero la imagen de la UI ya no lo necesita. El núcleo gestiona la autenticación con JWT firmados y refresh rotatorio. El checkout
es server-side: el navegador solo envía ids de producto y cantidades, y el núcleo recarga el
carrito, bloquea los productos, recalcula todos los importes en euros y persiste el pedido. El pago
y las notificaciones son asíncronos, con Kafka transportando eventos de dominio y MySQL guardando un
outbox para que una caída no pierda un evento de pago.

## Servicios

| Servicio | Puerto | Responsabilidad |
|---|---|---|
| `shopstack-server` | 8081 | Usuarios, autenticación, productos, categorías, carrito, pedidos |
| `shopstack-payment-service` | 8082 | Pagos con Stripe, estado del pago, idempotencia |
| `shopstack-notification-service` | 8083 | Notificaciones por email a partir de eventos |
| `shopstack-ui` | 8080 (nginx) | Tienda en React con Vite |

Infraestructura: MySQL 8, Kafka (KRaft), Redis 7 y Nginx, definidos en
`development/docker-compose.yml`.

## Moneda y checkout

- **Una sola moneda.** EUR es la única moneda aceptada, almacenada, cobrada y formateada. No hay
  ninguna ruta alternativa de moneda en el código ni en la configuración.
- **Precios en el servidor.** `POST /api/order` acepta una lista opcional de ids de producto y
  cantidades. Los importes, el estado y la moneda del cuerpo se ignoran. El servidor carga el
  carrito del usuario autenticado, bloquea las filas de producto por id, relee los precios actuales,
  comprueba el stock y calcula subtotal, impuestos y total con `BigDecimal`.
- **Devoluciones y reembolsos.** Un cliente puede pedir una devolución total o parcial de un pedido
  `PAID`/`FULFILLED` (`POST /api/returns`). El servidor bloquea el pedido, rechaza cantidades
  superiores a las compradas y calcula el importe desde las líneas persistidas. La aprobación
  restaura stock y escribe `refund.requested` en el outbox; el servicio de pagos valida el pago
  original y llama a Stripe con una clave de idempotencia por devolución. La devolución solo pasa a
  `REFUNDED` cuando `refund.result` confirma `SUCCEEDED`. Ver
  [ADR 0007](docs/adr/0007-order-returns-and-refunds.md).
- **Promociones y cupones.** `POST /api/order` acepta un `promotionCode` opcional. El servidor
  valida el código contra el carrito persistido, la vigencia y los límites totales y por usuario,
  bloquea la fila de la promoción y calcula el descuento. El descuento se guarda en el pedido y se
  reparte entre las líneas, así que las devoluciones reembolsan lo realmente pagado.
  `POST /api/promotions/quote` es solo una vista previa del carrito; los administradores gestionan
  códigos en `/api/admin/promotions`. Ver [ADR 0009](docs/adr/0009-promotions-and-coupons.md).
- **Checkouts abandonados.** Un job cancela pedidos `CREATED`/`PAYMENT_PENDING` más antiguos que
  `ORDER_EXPIRY_TIMEOUT` (15 minutos por defecto), libera stock y registra una métrica. Es seguro en
  todas las réplicas porque cada pedido se bloquea y se reevalúa. Un cobro tardío de un pedido
  expirado sigue la ruta de reembolso manual.
- **Reconciliación de reembolsos.** Un job del servicio de pagos reintenta reembolsos `PENDING` con
  la clave de idempotencia estable `return-refund-<returnId>`, backoff exponencial y fallo terminal
  tras `REFUND_RECONCILE_MAX_ATTEMPTS` (8 por defecto). Ver
  [ADR 0010](docs/adr/0010-order-expiry-and-refund-reconciliation.md).
- **Pendiente no es éxito.** El 200 de `POST /api/payment/{orderId}` solo confirma que la petición
  fue aceptada. La tienda muestra un estado pendiente y consulta `GET /api/order/{id}` hasta
  `PAID`/`SUCCEEDED` o `PAYMENT_FAILED`/`FAILED`/`CANCELLED`; no limpia el formulario ni muestra
  éxito antes de esa confirmación.
- **Pago en el servidor.** `POST /api/payment/{orderId}` registra un pago por el total del pedido y
  publica un evento `payment.requested`; el cobro en Stripe usa ese importe del servidor, nunca el
  que envía el navegador. Los webhooks de Stripe también se validan contra el importe y la moneda
  guardados.
- **Formato.** La tienda formatea todos los importes con `formatCurrency` (locale `en-IE`, EUR, dos
  decimales), incluido el mensaje de mínimo de 0,50 €. El servicio de notificaciones formatea los
  importes de los emails con la moneda que lleva el evento.
- **Impuestos.** `shopstack.orders.tax-rate` es una tasa plana y vale `0.00` por defecto; se aplica
  por línea al crear el pedido.

## Inicio rápido

```bash
cd development
cp .env.example .env            # completa los valores obligatorios
docker compose up --build
```

La tienda queda en `http://localhost`. Compose publica MySQL y Kafka para depurar en local; Redis se
publica solo en `127.0.0.1` y exige contraseña. Nginx aplica un límite estricto a `/api/auth/` y un
presupuesto genérico por IP al resto de rutas de la API.

El stack no arranca hasta que estos secretos estén definidos (ver `development/.env.example`):

| Variable | Servicio |
|---|---|
| `MYSQL_ROOT_PASSWORD` | MySQL y todos los servicios que se conectan a él |
| `JWT_SECRET` | servicio núcleo (firma de tokens) |
| `REDIS_PASSWORD` | Redis y la caché del servicio núcleo |
| `STRIPE_API_KEY` | servicio de pagos |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | servicio de notificaciones |

`STRIPE_WEBHOOK_SECRET` y `AUTH_COOKIE_SECURE` son opcionales en local; define el primero para
recibir callbacks de Stripe y el segundo como `true` cuando el stack se sirva por HTTPS.

Si un servicio se arranca directamente con Maven (fuera de Compose), exporta también
`DB_USERNAME` y `DB_PASSWORD`; Compose sobrescribe `SPRING_DATASOURCE_*` con `MYSQL_ROOT_PASSWORD`.

## Desarrollo local

```bash
# solo infraestructura
cd development && docker compose up mysql kafka redis

# credenciales de base de datos para ejecución directa (Compose define SPRING_DATASOURCE_*)
export DB_USERNAME=root
export DB_PASSWORD='tu-password-root-de-mysql'
export REDIS_PASSWORD='tu-password-de-redis'

# los contratos compartidos deben estar en el repositorio Maven local
mvn -f shopstack-shared/pom.xml install -DskipTests

# servicios
cd shopstack-server && mvn spring-boot:run
cd shopstack-payment-service && mvn spring-boot:run
cd shopstack-notification-service && mvn spring-boot:run

# tienda
cd shopstack-ui && npm ci && npm run dev
```

Requiere Java 21+ y Node 20.19+ (o 22.12+). Cada servicio tiene su esquema (`shopstack`,
`shopstack_payment_service`, `shopstack_notification_service`) y aplica migraciones Flyway al
arrancar.

## Imágenes de contenedor

Cada módulo tiene un Dockerfile de producción. Las imágenes Java corren con el usuario sin
privilegios `shopstack` (UID 1001), leen `JAVA_OPTS` (G1, 75% de la memoria del contenedor y salida
ante OOM por defecto) y comprueban `/actuator/health`. La imagen de la UI compila el bundle de Vite
y es un edge Nginx autocontenido en el puerto 8080: sirve la SPA con `/health` y fallback SPA,
enruta `/api/` al núcleo y `/api/webhooks/stripe` y `/payment-api/` al servicio de pagos. Los
upstreams salen de `CORE_UPSTREAM` y `PAYMENT_UPSTREAM` (renderizados con `envsubst`), y el bundle
usa la misma origen por defecto, nunca `localhost`. Define `VITE_API_BASE_URL` solo si la API vive
en otro origen:

```bash
docker build -t shopstack/shopstack-server shopstack-server
docker build -t shopstack/shopstack-payment-service shopstack-payment-service
docker build -t shopstack/shopstack-notification-service shopstack-notification-service
docker build -t shopstack/shopstack-ui shopstack-ui
```

GitHub Actions construye las cuatro imágenes en el job `images`.

## Despliegue y operación

La ruta de producción es Kubernetes: hay un chart Helm mínimo en
[`deploy/helm/shopstack`](deploy/helm/shopstack). Despliega los cuatro servicios detrás del Nginx de
la UI, con probes, requests/limits y referencias a Secrets existentes; MySQL, Kafka y Redis son
dependencias externas. CI ejecuta `helm lint`, `helm template` y valida la configuración Nginx de
producción con `nginx -t`.

```bash
helm lint deploy/helm/shopstack
helm template shopstack deploy/helm/shopstack --namespace shopstack > /tmp/shopstack.yaml
helm upgrade --install shopstack deploy/helm/shopstack --namespace shopstack --wait
```

Flyway se ejecuta al arrancar cada servicio y es solo hacia delante. El
[runbook de despliegue, migraciones y rollback](docs/runbook.md) cubre el contrato de secretos, las
reglas expand/contract, los interruptores de emergencia de ambos schedulers y la restauración de la
base de datos.

## Pruebas

```bash
# backend: 372 métodos de prueba unitaria entre los tres servicios, con umbrales JaCoCo
mvn -B verify -Pcoverage -Dit.skip=true

# tienda: 69 pruebas Jest, umbrales de cobertura y build de producción
cd shopstack-ui && npm ci && npm run test:coverage -- --watchAll=false && npm run build
```

El perfil `coverage` del backend exige umbrales de línea y rama por servicio (servidor 80%/60%,
pagos 65%/50%, notificaciones 70%/40%). La configuración Jest de la UI exige 65% de sentencias y
líneas, 50% de funciones y 40% de ramas. Los informes se escriben en cada `target/site/jacoco/` y en
`shopstack-ui/coverage/`. La ejecución local de verificación registró servidor 86,49%/65,73%, pagos
82,38%/64,88%, notificaciones 73,33%/60,00% y UI 74,39% sentencias / 73,78% líneas / 50,88% ramas /
58,52% funciones, todo por encima de sus umbrales.

El módulo `shopstack-it` contiene 60 métodos de prueba de integración de caja negra con Testcontainers
(MySQL, Kafka y Redis) y RestAssured. Arrancan el servicio real, así que necesitan Docker pero no un
stack externo:

```bash
mvn -B -pl shopstack-it -am test -Dit.skip=false
```

GitHub Actions ejecuta el mismo comando en el job `integration`; Testcontainers usa el daemon de
Docker que proporciona el runner `ubuntu-latest`.

`PaymentFlowIntegrationTest` de `shopstack-payment-service` arranca ese servicio con H2 y un cliente
Stripe mockeado, y ejecuta el inbox, el outbox y el webhook reales. Cubre el camino timeout ambiguo →
`payment_intent.succeeded` sin red ni Docker. La suite de caja negra `shopstack-it` no arranca el
proceso de pagos: consume el evento real `payment.requested` y publica eventos `payment.result`, así
que la máquina de estados del núcleo, la compensación de stock y la ruta de Kafka sí se prueban
contra MySQL y Kafka reales.

La prueba de humo de Flyway compara el historial aplicado con las migraciones del classpath en vez
de fijar un número, así que añadir un `V*` nuevo no vuelve a romper la suite.

## Interfaz

| Tienda | Carrito y pago |
|---|---|
| ![Tienda](docs/screenshots/02-storefront.png) | ![Carrito](docs/screenshots/03-cart.png) |

| Productos del vendedor | Añadir producto |
|---|---|
| ![Productos del vendedor](docs/screenshots/05-seller-products.png) | ![Añadir producto](docs/screenshots/06-add-product.png) |

| Acceso | Búsqueda |
|---|---|
| ![Acceso](docs/screenshots/01-login.png) | ![Búsqueda](docs/screenshots/07-search.png) |

![Recorrido](docs/screenshots/shopstack-flow.gif)

Capturas tomadas del stack de Compose con el catálogo de demostración.

## Datos de demostración

```bash
cd development
docker compose up -d mysql redis kafka shopstack-server shopstack-ui nginx
./seed/seed-demo.sh
```

El script carga seis productos y dos cuentas (`seller` y `user`, ambas con
`DemoPassw0rd!`). Ver [development/seed](development/seed/README.md).

## Observabilidad y carga

Cada servicio expone métricas de Micrometer en `/actuator/prometheus`. El endpoint solo
es público para `health` e `info`; el resto exige un peer de red privada, que es como
Prometheus lo consulta. El perfil de monitorización añade Prometheus con reglas de
checkout, pagos, lag de Kafka y outbox, además de un dashboard de Grafana provisionado:

```bash
docker compose --profile monitoring up -d prometheus grafana
# Prometheus: http://localhost:9090 (alertas en /alerts)
# Grafana:    http://localhost:3000 (dashboard Shopstack overview)
```

El outbox publica `shopstack_outbox_pending_events`, `shopstack_outbox_ready_events` y
`shopstack_outbox_oldest_pending_seconds`, así que un publisher atascado se ve antes de
que dejen de llegar notificaciones o resultados de pago. Los jobs de compensación publican
`shopstack_orders_stale`, `shopstack_orders_expired_total`, `shopstack_refunds_pending`,
`shopstack_refunds_oldest_pending_seconds` y
`shopstack_refunds_reconciliation_attempts_total`, con alertas para backlogs y reintentos agotados.
Las condiciones de alerta y los paneles están documentados en [observability.md](docs/observability.md).

```bash
k6 run perf/shopstack-load.js
```

El script mantiene 10 usuarios virtuales navegando el catálogo durante 30 segundos y
falla si el p95 supera 500 ms o los errores pasan del 1%. Los resultados de la corrida
de referencia están en [docs/performance.md](docs/performance.md).

## Webhooks de Stripe

`payment-service` expone `POST /api/webhooks/stripe`. El endpoint verifica la cabecera
`Stripe-Signature` contra `STRIPE_WEBHOOK_SECRET`, aplica
`payment_intent.succeeded` y `payment_intent.payment_failed` al pago local y publica el
resultado una sola vez. Una entrega duplicada se ignora por el inbox. Un evento `succeeded`
puede reparar un pago que la llamada síncrona marcó `FAILED` (por ejemplo, tras un timeout),
mientras que un `payment_failed` tardío nunca degrada un pago que ya había triunfado. Un timeout
de red de Stripe deja el pago en `PENDING`, no en `FAILED`, para que el webhook siga siendo la
fuente de verdad.

Cada entrega se registra en `stripe_webhook_events` con su payload y su contador de intentos. Un
payment intent desconocido (típicamente un webhook que llegó antes del commit del pago) devuelve
`503` con `Retry-After`, para que Stripe reintente en vez de perder el evento. Un desajuste de
importe o moneda devuelve `409` y queda en la tabla para reconciliación. Solo los eventos
procesados, duplicados o ignorados explícitamente devuelven `200`.

## Tecnologías

| Área | Tecnologías |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security, Spring Data JPA, Flyway, Kafka, Redis, MySQL 8 |
| Pagos | SDK de Stripe, claves de idempotencia, outbox transaccional |
| Frontend | React 18, TypeScript, Vite, MUI, Redux Toolkit, diccionarios de i18n |
| Entrega | Docker Compose, Nginx, Helm, GitHub Actions |

## Estructura del repositorio

```
shopstack-shared/              entidad base JPA y contratos de eventos Kafka compartidos
shopstack-server/              API núcleo: usuarios, productos, carrito, pedidos
shopstack-payment-service/     pagos con Stripe y outbox
shopstack-notification-service/ notificaciones por email
shopstack-ui/                  tienda en React
shopstack-it/                  pruebas de integración con Testcontainers
development/                   Docker Compose, Nginx y arranque de MySQL
deploy/helm/shopstack/         Chart Helm mínimo de producción
docs/adr/                      registros de decisiones de arquitectura
```

## Decisiones de arquitectura

Las decisiones sobre precios, autenticación, garantías de entrega y webhooks están registradas en
[`docs/adr/`](docs/adr/README.md).

## Notas de seguridad

- Las contraseñas se hashean con BCrypt y deben tener 12–255 caracteres con mayúscula, minúscula,
  dígito y símbolo (`PasswordPolicy`). La misma regla se aplica al registro y al cambio de contraseña.
- Los access tokens son JWT de vida corta con `iss`, `aud`, `jti` y `tv` (versión del token). Se
  verifican firma, emisor y audiencia antes de autenticar, así que un token emitido para otro
  servicio no se puede reutilizar. El logout, el cambio de contraseña y los cambios administrativos
  de rol/estado incrementan `token_version` y revocan los refresh tokens, así que `JwtAuthFilter`
  rechaza inmediatamente cualquier access token anterior. Las cuentas deshabilitadas se rechazan
  tanto en login como en el filtro. Ver
  [ADR 0006](docs/adr/0006-password-policy-and-token-revocation.md).
- Los refresh tokens rotan, se guardan como hashes SHA-256 y se agrupan por familias para detectar
  reutilización.
- Cada intento de pago lleva clave de idempotencia, así que un reintento no cobra dos veces. Reusar
  una clave completada o pendiente no hace nada; reusar la clave de un intento `FAILED` devuelve
  `409` con `payment_retry_requires_new_idempotency_key`, y la tienda descarta la clave para que el
  siguiente clic cree un intento nuevo. La creación de pedidos también exige `Idempotency-Key` con
  restricción única por usuario. Los eventos de webhook de Stripe se guardan en un inbox y se
  comparan con el importe y la moneda del pedido antes de aplicarse; los desconocidos o desajustados
  se persisten para reconciliación y nunca se confirman con `200`.
- La API solo se expone a través de Nginx, que además envía cabeceras `Content-Security-Policy`,
  HSTS, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` y `Permissions-Policy`. Nginx
  no hereda `add_header` en un `location` que declara el suyo, así que `/api/auth/` y los assets de la
  tienda repiten el conjunto completo; `NginxSecurityHeadersTest` verifica ambas configuraciones y
  falla si se pierde una cabecera. Los Dockerfiles de producción de la tienda usan el mismo conjunto.
- Redis tiene contraseña y se publica solo en loopback. La aplicación no cachea entidades `User`:
  contienen el hash BCrypt, los roles y la versión del token, así que solo se cachean modelos de
  lectura no sensibles como la lista de categorías.
- `/actuator/health` y `/actuator/info` son públicos; metrics y Prometheus exigen un peer de
  loopback/red privada, de modo que un endpoint nuevo no se vuelve público por accidente.
- Los secretos vienen de variables de entorno; los valores de ejemplo del compose son marcadores.
- Los Dockerfiles de producción ejecutan los servicios Java como usuario sin privilegios e incluyen
  healthchecks.
- Los contratos compartidos de eventos y entidades viven en `shopstack-shared`; ver
  [ADR 0008](docs/adr/0008-shared-contracts-and-actuator-exposure.md).

## Limitaciones conocidas

- `npm audit` reporta dos avisos moderados en `react-router` 6.x. La corrección exige React Router 7,
  un salto mayor incompatible, así que no se forzó. `vite` se actualizó a 7.3.8 y no queda ningún
  aviso alto ni de runtime de producción: `npm audit --omit=dev --audit-level=high` devuelve 0.
- El mínimo de 0,50 € es una protección de la tienda. La API no rechaza pedidos menores; el importe
  cobrado sigue siendo el total calculado por el servidor.
- El access token vive solo en memoria (la slice `jwt` está en la lista negra de Redux Persist); un
  recargado de página necesita un refresh token. Los refresh tokens son cookies HttpOnly.
- Los vendedores gestionan sus productos, pero no existe una vista de pedidos por vendedor:
  `/api/order/my-orders` solo devuelve los pedidos del comprador autenticado.
- Los reembolsos usan la API de Stripe con clave de idempotencia y outbox/inbox. Los reembolsos
  pendientes se reintentan automáticamente con backoff; tras el máximo configurado la devolución
  sigue `APPROVED` con el error guardado para un operador. No hay intercambios ni crédito de tienda.
- Las promociones son una por pedido. No hay apilamiento, cupones por producto ni campañas
  automáticas, y la tienda no tiene pantalla de administración de promociones (la API admin y
  Swagger la cubren).
- El email usa credenciales SMTP en variables de entorno planas.
- No hay índice de búsqueda de productos; la búsqueda va contra MySQL.
- No hay suite end-to-end de navegador; la cobertura de UI viene de Jest y Testing Library, y la
  suite de integración del backend es de caja negra sobre HTTP/Kafka.

## Licencia

MIT. Ver [LICENSE.md](LICENSE.md).
