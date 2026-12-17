# PingCRM (Quarkus port)

Réplica fiel del demo oficial [inertiajs/pingcrm](https://github.com/inertiajs/pingcrm)
(Laravel + Vue 3) construida sobre **Quarkus 3.40.1.2** y la librería local
**quarkus-inertia 0.0.8** (`io.github.diovamny.quarkus.inertia:quarkus-inertia:0.0.8`,
con `quarkus-inertia-security:0.0.8` e `inertia-core:0.0.8`).

## Requisitos

- JDK 21
- Maven 3.9+
- Node 24.21+ / npm (el build de Maven fija Node v24.21.0; solo hace falta
  para reconstruir el frontend)

## Credenciales demo

| Usuario             | Password | Rol   |
| ------------------- | -------- | ----- |
| johndoe@example.com | secret   | owner |

## Comandos

```bash
# 1. Instalar la librería quarkus-inertia (raíz del repo)
mvn -q install -DskipTests

# 2. Frontend (solo necesario si cambias los fuentes de webui/)
cd src/main/webui
npm install
npm run build        # escribe en src/main/resources/META-INF/resources/assets

# 3. Backend: test + build
mvn verify           # 25 tests (QuarkusTest + REST Assured)

# 4. Ejecutar
mvn quarkus:dev      # http://localhost:8080
# o
java -jar target/quarkus-app/quarkus-run.jar
```

El primer arranque crea la BD H2 en `data/pingcrm.mv.db` y la rellena con el
seed demo (cuenta "Acme Corporation", John Doe, 100 organizaciones y 100
contactos deterministas con Faker seed 42).

## Arquitectura

- **API reactiva**: controllers devuelven `Uni<Object>` con `@Blocking`
  (obligatorio: el `AuthFilter` hace consultas de sesión y la BD es H2, sin
  soporte reactivo).
- **Persistencia**: Hibernate ORM + Panache (imperativo) con repos propios,
  migraciones Flyway (`db/migration/V1..V5`), generadores de secuencia
  `allocationSize=1` y naming físico snake_case.
- **Sesión**: Vert.x (`vertx-web.session`) con `SessionConfig`; el `AuthFilter`
  protege rutas (públicas: `assets`, `img`, `build`, `login`, `logout`) y
  comparte `auth` en cada request.
- **Imágenes**: `ImagesController` reemplaza a League Glide (resize/crop
  server-side con `?w&h&fit=crop`, anti path-traversal).
- **Frontend**: Vue 3 + Tailwind 4 en `src/main/webui` (port completo de los
  fuentes oficiales adaptado a Inertia v3: `useForm`, `router.*`, composable
  `useSyncErrors` para errores flash).

## Decisiones de port

- **H2 en lugar de MySQL**: el demo oficial usa MySQL; aquí H2 archivo
  (`jdbc:h2:file:./data/pingcrm`) para cero dependencias externas.
- **CSRF propiedad del framework** (`inertia.security.mode=framework`):
  `quarkus-rest-csrf` valida las mutaciones JAX-RS con la misma cookie
  `XSRF-TOKEN` que el cliente oficial de Inertia v3 devuelve como cabecera
  `X-XSRF-TOKEN`. El alias heredado `inertia.csrf-enabled` está obsoleto en
  0.0.8; no usarlo en código nuevo.
- **Validación**: los errores de validación se redirigen de vuelta con flash
  `errors` (303 en non-GET, 302 en GET), reproducido por
  `PrecognitionExceptionMapper`.
- **Soft delete**: los `update`/`softDelete`/`restore` usan `merge` en vez de
  `persist` porque las entidades llegan detached (read sin transacción).

## Estructura

```
src/main/java/com/example/pingcrm/
  controller/   Auth, Dashboard, Organizations, Contacts, Users, Reports, Images
  service/      AuthService, OrganizationService, ContactService, UserService, Pagination
  repository/   repos Panache
  entity/       Account, User, Organization, Contact
  dto/          LoginForm, OrganizationForm, ContactForm, UserForm, FormValidator
  config/       AuthFilter, SessionConfig
  seed/         DataSeeder
src/main/webui/            frontend Vue (port)
src/test/java/  PingCrmTest (25 tests)
```
