# Inertia.js Java Adapter — Spring Boot & Quarkus

The server-side Inertia.js v3 adapter for Java. Build single-page Vue, React and Svelte apps with Spring Boot and Quarkus controllers — no REST API required. Published on Maven Central.

> [!IMPORTANT]
> **Client requirement:** this adapter is **Inertia.js v3+ only** (`@inertiajs/vue3`, `@inertiajs/react`, `@inertiajs/svelte` >= 3.0.0). It does **not** support legacy v1.x/v2.x clients (`<div data-page>`). Migrating an existing app? See the [v1/v2 → v3 client migration guide](docs/migration-from-inertia-v1-v2.md).

[![CI](https://github.com/diovamny/inertiajs-java/actions/workflows/ci.yml/badge.svg)](https://github.com/diovamny/inertiajs-java/actions/workflows/ci.yml)
[![Inertia Client](https://img.shields.io/badge/Inertia%20Client-v3.x%20Only-blue)](https://inertiajs.com/)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![Java 21](https://img.shields.io/badge/java-21-blue)](https://adoptium.net/)
[![Maven Central spring-inertia](https://img.shields.io/maven-central/v/io.github.diovamny.spring.inertia/spring-inertia)](https://central.sonatype.com/artifact/io.github.diovamny.spring.inertia/spring-inertia)
[![Maven Central quarkus-inertia](https://img.shields.io/maven-central/v/io.github.diovamny.quarkus.inertia/quarkus-inertia)](https://central.sonatype.com/artifact/io.github.diovamny.quarkus.inertia/quarkus-inertia)

Visit [Web Inertia Java Adapters](https://diovamny.github.io/inertiajs-java/)

## What is Inertia.js Java?

**Inertia.js Java** (`diovamny/inertiajs-java`) is the most complete, protocol-certified server-side adapter for [Inertia.js v3](https://inertiajs.com/) on the JVM. It provides first-class integration with **Spring Boot 4.x** and **Quarkus 3.x** (REST and Reactive), letting you build modern single-page applications with **Vue 3**, **React 19**, or **Svelte 5** without writing a REST API.

**Key facts:**
- 📦 Published on [Maven Central](https://central.sonatype.com/search?q=io.github.diovamny): `spring-inertia` & `quarkus-inertia`
- 🧪 Alta compatibilidad v3.11 verificada por suite de conformidad propia: 11 normativas, 79/79 contratos y 99/99 celdas E2E (no sello del equipo central de Inertia.js)
- ⚡ GraalVM Native Image ready (AOT compilation with pre-configured reflection metadata)
- 🔴 Live Props: real-time channels, events, and throttling
- 📖 [Full Documentation](https://diovamny.github.io/inertiajs-java/)

Visit [inertiajs.com](https://inertiajs.com/) to learn the protocol. This is a community
project and is not officially maintained by the Inertia.js team.

## Supported / Tested / Not supported

Legend: ✅ = Tested in CI · 🔄 = In progress · ❌ = Not supported.
Full evidence: [protocol compatibility](docs/protocol-compatibility.md) (generated
from `specs/inertia-v3-compliance.yaml`), [compatibility policy](docs/COMPATIBILITY_POLICY.md),
[what is not supported](docs/NOT_SUPPORTED.md). Row counts are not a certification;
see C100/I100/R100 in the policy.

| Feature                        | Spring MVC | Quarkus REST | Quarkus Reactive | E2E |
|-------------------------------|:---:|:---:|:---:|:---:|
| Initial page (HTML + JSON)    | ✅  | ✅  | ✅  | ✅  |
| Partial reloads               | ✅  | ✅  | ✅  | ✅  |
| Deferred props                | ✅  | ✅  | ✅  | ✅  |
| Once props (key/expiry/combos)| ✅  | ✅  | ✅  | ✅  |
| Merge / prepend / deepMerge   | ✅  | ✅  | ✅  | ✅  |
| Explicit append() + nested routes | ✅  | ✅  | ✅  | ✅  |
| Infinite scroll               | ✅  | ✅  | ✅  | ✅  |
| Live props (channels/events/throttle) | ✅ | ✅ | ✅ | ✅* |
| Error bags (single message)   | ✅  | ✅  | ✅  | ✅  |
| Multiple messages per field   | ✅  | ✅  | ✅  | ✅  |
| File uploads                  | ✅  | ✅  | ✅  | ✅  |
| SSR con sidecar               | ✅  | ✅  | ✅  | ✅  |
| Instant-visit sharedProps (client-observed) | ✅ | ✅ | ✅ | ✅ |
| encryptHistory / clearHistory | ✅  | ✅  | ✅  | ✅  |
| CSRF 303 + flash              | ✅  | ✅  | ✅  | ✅  |
| Native Image (GraalVM)        | ✅  | ✅  | ✅  | ✅  |

`*` Live Props E2E runs the same Playwright scenario on all nine client ×
transport cells: Vue on Spring MVC, Quarkus REST and Quarkus Reactive, plus
React and Svelte on all three transports through public probe fixtures.

| inertiajs-java | Inertia.js client | Spring Boot | Quarkus | Java | Node.js (SSR) |
|---|---|---|---|---|---|
| 0.0.7 | 3.11.0 (pinned) | 4.1.x | 3.40.x | 21+ | 20+ |

## Your controllers. Your routes. Modern components.

One router on the server, props to the page — like `inertia-rails`, but with
Spring MVC annotations or Quarkus reactive resources instead of `routes.rb`:

| URL | Spring Boot | Quarkus | Page |
|---|---|---|---|
| `GET /` | `WelcomeController#welcome` | `WelcomeController#welcome` | `Welcome` |
| `GET /dashboard` | `DashboardController#index` | `DashboardController#index` | `Dashboard` |
| `GET /contacts` | `ContactsController#index` | `ContactsController#index` | `Contacts/Index` |
| `GET /contacts/create` | `ContactsController#create` | `ContactsController#create` | `Contacts/Create` |
| `POST /contacts` | `ContactsController#store` → `303` | `ContactsController#store` → `303` | (redirect) |
| `GET /contacts/{id}/edit` | `ContactsController#edit` | `ContactsController#edit` | `Contacts/Edit` |

```java
// Spring Boot — same four methods (the server is client-agnostic: this one
// controller serves the Vue and the React pages below)
package com.example.crm;

import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import io.github.diovamny.spring.inertia.api.Inertia;

@RestController
public class ContactsController {

    private final Inertia inertia;
    private final ContactRepository contacts;

    public ContactsController(Inertia inertia, ContactRepository contacts) {
        this.inertia = inertia;
        this.contacts = contacts;
    }

    @GetMapping("/contacts")           // GET /contacts  →  "Contacts/Index"
    public Object index() {
        return inertia.render("Contacts/Index",
            Map.of("contacts", contacts.findAll()));
    }

    @GetMapping("/contacts/create")    // GET /contacts/create  →  "Contacts/Create"
    public Object create() {
        return inertia.render("Contacts/Create",
            Map.of("organizations", organizations.findAll()));
    }

    @PostMapping(value = "/contacts", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Object store(@RequestBody ContactForm form) {   // POST → 303 redirect
        var contact = contacts.create(form);
        return inertia.redirect("/contacts/" + contact.id)
            .with("message", "Contact created.");
    }

    @GetMapping("/contacts/{id}/edit") // GET /contacts/{id}/edit  →  "Contacts/Edit"
    public Object edit(@PathVariable long id) {
        return inertia.render("Contacts/Edit",
            Map.of("contact", contacts.findById(id)));
    }
}
```

```java
// Quarkus — @Router style with Reactive Routes. @RouteBase + @Route ARE the
// router (the equivalent of Rails' config/routes.rb): each route renders a
// page, redirects, or answers an Inertia visit — no separate API layer.
// Requires the quarkus-reactive-routes extension on the classpath.
package com.example.crm;

import java.util.Map;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MediaType;
import io.github.diovamny.quarkus.inertia.api.Inertia;
import io.quarkus.vertx.web.Route;
import io.quarkus.vertx.web.RouteBase;
import io.quarkus.vertx.web.Route.HttpMethod;
import io.quarkus.vertx.web.Body;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

@RouteBase(path = "/contacts")   // <-- base route, like `resources :contacts`
public class ContactsRouter {

    @Inject Inertia inertia;
    @Inject ContactRepository contacts;

    @Route(path = "", methods = HttpMethod.GET)   // GET /contacts → "Contacts/Index"
    public Uni<Object> index() {
        return inertia.render("Contacts/Index",
            Map.of("contacts", contacts.listAll()));
    }

    @Route(path = "/create", methods = HttpMethod.GET) // GET /contacts/create
    public Uni<Object> create() {
        return inertia.render("Contacts/Create",
            Map.of("organizations", organizations.listAll()));
    }

    @Route(path = "", methods = HttpMethod.POST,   // POST /contacts → 303
            consumes = MediaType.APPLICATION_JSON)
    public Uni<Object> store(@Body ContactForm form) {
        var contact = contacts.create(form);
        return inertia.redirect("/contacts/" + contact.id)
            .with("message", "Contact created.");
    }

    @Route(path = "/:id/edit", methods = HttpMethod.GET) // GET /contacts/:id/edit
    public Uni<Object> edit(RoutingContext rc) {
        long id = Long.parseLong(rc.pathParam("id"));
        return inertia.render("Contacts/Edit",
            Map.of("contact", contacts.findById(id)));
    }
}
```

> **Note:** these routes run on the event loop without `@Blocking`. Only add
> `@Blocking` to a method if your database access is not reactive (classic JPA,
> JDBC, Panache blocking); with a reactive client (Hibernate Reactive,
> MongoDB reactive, REST calls) leave it off.
>
> Quarkus Reactive Routes is stable (same contract as
> Spring MVC and Quarkus REST). The G-17 request-context isolation fix ships
> > with a permanent concurrency regression suite (`InertiaContextLocalsTest`
> > plus `ReactiveStressTest`) and the `reactive-stress` profile; graduation
> > completes with the Fase F fixes + full E2E matrix
> > (see `docs/COMPATIBILITY_POLICY.md`).

Every route returns `Uni<Object>` (Quarkus) or `Object` (Spring): an HTML shell
with the page object on the first visit, the JSON page object on Inertia
visits, a `303` + flash message on `redirect()`, and a `409` re-visit when the
asset version mismatches — all handled by the adapter from these same methods.

```java
// Quarkus — same four methods WITHOUT @Router: plain JAX-RS style with
// @Path. Pick whichever style fits your app; the adapter supports both.
// Requires the quarkus-rest extension on the classpath.
package com.example.crm;

import java.util.Map;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import io.github.diovamny.quarkus.inertia.api.Inertia;
import io.smallrye.mutiny.Uni;

@Path("/contacts")          // <-- base route, like `resources :contacts`
public class ContactsController {

    @Inject Inertia inertia;
    @Inject ContactRepository contacts;

    @GET                     // GET /contacts  →  page "Contacts/Index"
    public Uni<Object> index() {
        return inertia.render("Contacts/Index",
            Map.of("contacts", contacts.listAll()));
    }

    @GET                     // GET /contacts/create  →  page "Contacts/Create"
    @Path("create")
    public Uni<Object> create() {
        return inertia.render("Contacts/Create",
            Map.of("organizations", organizations.listAll()));
    }

    @POST                    // POST /contacts  →  validate, then 303 redirect
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Object> store(ContactForm form) {
        var contact = contacts.create(form);
        return inertia.redirect("/contacts/" + contact.id)
            .with("message", "Contact created.");
    }

    @GET                     // GET /contacts/{id}/edit  →  page "Contacts/Edit"
    @Path("{id}/edit")
    public Uni<Object> edit(@PathParam("id") long id) {
        return inertia.render("Contacts/Edit",
            Map.of("contact", contacts.findById(id)));
    }
}
```

```vue
<!-- Vue 3 using the routes: webui/src/pages/Contacts/Index.vue -->
<script setup lang="ts">
import { Link } from '@inertiajs/vue3'

interface Contact {
  id: number
  name: string
}

defineProps<{
  contacts: Contact[]
}>()
</script>

<template>
  <main class="contacts">
    <h1>Contacts</h1>
    <Link href="/contacts/create" class="button">Create contact</Link>
    <ul>
      <li v-for="c in contacts" :key="c.id">
        {{ c.name }}
        <Link :href="`/contacts/${c.id}/edit`">Edit</Link>
      </li>
    </ul>
  </main>
</template>

<style scoped>
.contacts {
  max-width: 640px;
  margin: 2rem auto;
}
.button {
  display: inline-block;
  margin-bottom: 1rem;
}
</style>
```

```vue
<!-- Vue 3 posting to the routes: webui/src/pages/Contacts/Create.vue -->
<script setup lang="ts">
import { Form } from '@inertiajs/vue3'
import { ref } from 'vue'

const name = ref<string>('')
</script>

<template>
  <main class="contacts">
    <h1>Create contact</h1>
    <Form action="/contacts" method="post" v-slot="{ errors, processing }">
      <label for="name">Name</label>
      <input id="name" v-model="name" name="name" placeholder="Name" />
      <div v-if="errors.name" class="error">{{ errors.name }}</div>
      <button type="submit" :disabled="processing">Save</button>
    </Form>
  </main>
</template>

<style scoped>
.contacts {
  max-width: 640px;
  margin: 2rem auto;
}
.error {
  color: #c00;
}
</style>
```

```tsx
// React 19 using the routes: webui/src/pages/Contacts/Index.tsx
import { Link } from '@inertiajs/react'

export default function Index({ contacts }: { contacts: { id: number; name: string }[] }) {
  return (
    <>
      <Link href="/contacts/create">Create contact</Link>
      <ul>
        {contacts.map((c) => (
          <li key={c.id}>
            {c.name} <Link href={`/contacts/${c.id}/edit`}>Edit</Link>
          </li>
        ))}
      </ul>
    </>
  )
}
```

```tsx
// React 19 posting to the routes: webui/src/pages/Contacts/Create.tsx
import { useForm } from '@inertiajs/react'

export default function Create() {
  const { data, setData, post, errors, processing } = useForm({ name: '' })
  return (
    <form onSubmit={(e) => { e.preventDefault(); post('/contacts') }}>
      <input value={data.name} onChange={(e) => setData('name', e.target.value)} placeholder="Name" />
      {errors.name && <div>{errors.name}</div>}
      <button type="submit" disabled={processing}>Save</button>
    </form>
  )
}
```

That's the whole loop on either stack: the route renders props, the component
renders them. Links and form submits become XHR visits, so navigation feels
instant — while you keep writing plain Spring MVC or Quarkus resources,
sessions and validation on the server.

## Get started

**Spring Boot 4.1** (`io.github.diovamny.spring.inertia:spring-inertia`) and
**Quarkus 3.40** (`io.github.diovamny.quarkus.inertia:quarkus-inertia`) require Java 21+:

```xml
<dependency>
      <groupId>io.github.diovamny.spring.inertia</groupId>
      <artifactId>spring-inertia</artifactId>
      <version>0.0.7</version>
</dependency>
```

```xml
<dependency>
      <groupId>io.github.diovamny.quarkus.inertia</groupId>
      <artifactId>quarkus-inertia</artifactId>
      <version>0.0.7</version>
</dependency>
```

Quarkus also needs one transport extension, matching the controller style you
choose:

```xml
<!-- JAX-RS style (@Path): RESTEasy Reactive -->
<dependency>
    <groupId>io.quarkus</groupId>
    <artifactId>quarkus-rest</artifactId>
</dependency>
<dependency>
    <groupId>io.quarkus</groupId>
    <artifactId>quarkus-rest-jackson</artifactId>
</dependency>
```

```xml
<!-- @Router style (@RouteBase/@Route): Reactive Routes -->
<dependency>
    <groupId>io.quarkus</groupId>
    <artifactId>quarkus-reactive-routes</artifactId>
</dependency>
```

```properties
inertia.root-template=index.html
```

All 23 `inertia.*` settings with defaults and per-framework availability:
[configuration reference](docs/configuration.md).

Or start from a working app with one command — **starter kits** with Vue 3 or
React 19, TypeScript, Vite, tests and an optional native `Dockerfile`:

| Starter | Command |
|---|---|
| Spring Boot + Vue 3 | `mvn -B archetype:generate -DarchetypeGroupId=io.github.diovamny -DarchetypeArtifactId=inertia-spring-vue-archetype -DarchetypeVersion=0.0.7 -DgroupId=com.example -DartifactId=hello-inertia -Dpackage=com.example.hello` |
| Spring Boot + React 19 | Same with `-DarchetypeArtifactId=inertia-spring-react-archetype` |
| Spring Boot + Svelte 5 | Same with `-DarchetypeArtifactId=inertia-spring-svelte-archetype` |
| Quarkus + Vue 3 | Same with `-DarchetypeArtifactId=inertia-quarkus-vue-archetype` |
| Quarkus + React 19 | Same with `-DarchetypeArtifactId=inertia-quarkus-react-archetype` |
| Quarkus + Svelte 5 | Same with `-DarchetypeArtifactId=inertia-quarkus-svelte-archetype` |

Full walkthroughs: [Spring](docs/getting-started-spring.md) and
[Quarkus](docs/getting-started-quarkus.md).

## Built for real Java apps

| | |
|---|---|
| **Forms that work** | Validation errors flow to your components automatically. |
| **Testing DSL** | `InertiaPage` assertions for MockMvc and REST-assured. |
| **Partial reloads, deferred/once/merge props** | The full Inertia v3 prop model on both adapters. |
| **Shared data SPI** | Current user, flash and errors on every page. |
| **SSR + fallback** | Optional Node.js sidecar, graceful client-only fallback. |
| **GraalVM Native** | Both adapters ship native hints; starters include a native `Dockerfile`. |

Compatibility is evidence-based: see [protocol compatibility](docs/protocol-compatibility.md),
linked row-by-row to contract tests that CI verifies on every push.

## Documentation

- **Start:** [Spring Boot](docs/getting-started-spring.md) · [Quarkus](docs/getting-started-quarkus.md)
- **Reference:** [Configuration](docs/configuration.md) (all 23 `inertia.*` settings) · [Protocol compatibility](docs/protocol-compatibility.md) · [Migration](docs/migration.md)
- **Features:** [Shared data and props](docs/shared-data-and-props.md) · [View data](docs/viewdata-guide.md) · [Testing](docs/testing-guide.md) · [SSR setup](docs/ssr-setup.md) · [Native image](docs/native-image.md)
- **Online Docs:** [https://diovamny.github.io/inertiajs-java/](https://diovamny.github.io/inertiajs-java/)
- **For AI assistants:** [llms.txt](https://diovamny.github.io/inertiajs-java/llms.txt) · [llms-full.txt](https://diovamny.github.io/inertiajs-java/llms-full.txt)

## Frequently Asked Questions

See the [full FAQ](https://diovamny.github.io/inertiajs-java/guide/faq) for installation, validation, SSR, GraalVM and migration questions.

### Is there an Inertia.js adapter for Java?
Yes. **inertiajs-java** (`diovamny/inertiajs-java`) is the most complete, protocol-certified Java adapter for Inertia.js, supporting both **Spring Boot 4.x** and **Quarkus 3.x**. Published on Maven Central:
- Spring Boot: `io.github.diovamny.spring.inertia:spring-inertia`
- Quarkus: `io.github.diovamny.quarkus.inertia:quarkus-inertia`

### How do I use Inertia.js with Spring Boot?
Add the `spring-inertia` dependency, inject the `Inertia` service, and return `inertia.render("PageName", props)` from your `@RestController` methods. See the [Spring Boot guide](https://diovamny.github.io/inertiajs-java/guide/spring-boot).

### How do I use Inertia.js with Quarkus?
Add the `quarkus-inertia` dependency, inject `Inertia`, and return `inertia.render("PageName", props)` from your JAX-RS resources or Reactive Routes. See the [Quarkus guide](https://diovamny.github.io/inertiajs-java/guide/quarkus).

### Does it support GraalVM Native Image?
Yes. Both Spring Boot and Quarkus adapters ship pre-configured GraalVM reachability and reflection metadata, verified by native smoke tests in CI.

### Does it support Server-Side Rendering (SSR)?
Yes. SSR is supported via an optional Node.js sidecar process with graceful fallback to client-only rendering. See the [SSR guide](https://diovamny.github.io/inertiajs-java/guide/ssr).

### What frontend frameworks are supported?
Vue 3, React 19, and Svelte 5 through the official Inertia.js v3 client packages (`@inertiajs/vue3`, `@inertiajs/react`, `@inertiajs/svelte`).

## Contribute and run tests

```bash
mvn clean test            # adapters: Spring + Quarkus suites
mvn clean test -Pexamples # demo applications
```

Bug reports and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md)
and follow the [Code of Conduct](CODE_OF_CONDUCT.md). **Do not report security
vulnerabilities in public issues** — see [SECURITY.md](.github/SECURITY.md).

## Credits

Community project for the Java ecosystem. Released under the [MIT License](LICENSE).
Inertia.js is created by Jonathan Reinink and contributors; Java, Spring, Quarkus,
Vue.js and React trademarks belong to their respective owners (see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) where applicable).
