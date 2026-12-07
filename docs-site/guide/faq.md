---
title: "Frequently Asked Questions"
description: "Common questions about using Inertia.js with Java, Spring Boot, and Quarkus. Installation, SSR, GraalVM, props, validation, and more."
---

# Frequently Asked Questions

## Is there an Inertia.js adapter for Java?

Yes. **inertiajs-java** ([`diovamny/inertiajs-java`](https://github.com/diovamny/inertiajs-java)) is a community-maintained Java adapter for Inertia.js, supporting both **Spring Boot 4.x** and **Quarkus 3.x** (REST and Reactive). It is published on [Maven Central](https://central.sonatype.com/search?q=io.github.diovamny) and ships its own conformance suite (11 normative protocol areas) — this is not an external certification.

Install it with:

::: code-group

```xml [Spring Boot]
<dependency>
    <groupId>io.github.diovamny.spring.inertia</groupId>
    <artifactId>spring-inertia</artifactId>
    <version>0.0.8</version>
</dependency>
```

```xml [Quarkus]
<dependency>
    <groupId>io.github.diovamny.quarkus.inertia</groupId>
    <artifactId>quarkus-inertia</artifactId>
    <version>0.0.8</version>
</dependency>
```

:::

## How do I use Inertia.js with Spring Boot?

Add the `spring-inertia` dependency to your `pom.xml`, then use the `Inertia` facade in your controllers:

```java
@RestController
public class HomeController {

    private final Inertia inertia;

    public HomeController(Inertia inertia) {
        this.inertia = inertia;
    }

    @GetMapping("/")
    public Object index() {
        return inertia.render("Home", Map.of(
            "title", "Welcome to Inertia Java"
        ));
    }
}
```

For a complete walkthrough, see the [Spring Boot guide](/guide/spring-boot).

## How do I use Inertia.js with Quarkus?

Add the `quarkus-inertia` dependency, inject `Inertia`, and return `inertia.render(...)` from your JAX-RS resources or Reactive Routes:

```java
@Path("/")
public class HomeResource {

    @Inject Inertia inertia;

    @GET
    public Uni<Object> index() {
        return inertia.render("Home", Map.of(
            "title", "Welcome to Inertia Java"
        ));
    }
}
```

For a complete walkthrough, see the [Quarkus guide](/guide/quarkus) and [Quarkus Reactive guide](/guide/quarkus-reactive).

## What frontend frameworks are supported?

Inertia.js Java works with any frontend supported by the official Inertia.js v3 client:

- **Vue 3** via `@inertiajs/vue3`
- **React 19** via `@inertiajs/react`
- **Svelte 5** via `@inertiajs/svelte`

The server-side adapter is client-agnostic: the same Java controller serves all three frontends without changes.

## What Java version is required?

**JDK 21 or later.** Both Spring Boot 4.1 and Quarkus 3.40 require Java 21 as their baseline.

## Does it support GraalVM Native Image?

Yes. Both adapters ship pre-configured GraalVM reflection and reachability metadata. The 6 starter kit archetypes include native `Dockerfile`s for production deployment. CI verifies native smoke tests on every release.

For details, see the [Native Image guide](/guide/native-image).

## Does it support Server-Side Rendering (SSR)?

Yes. SSR works via an optional Node.js sidecar process. If the sidecar is unavailable, the adapter falls back to client-only rendering gracefully.

For setup instructions, see the [SSR guide](/guide/ssr).

## How does validation work?

The adapter integrates with **Bean Validation** (Jakarta Validation). When a constraint violation occurs, the adapter automatically maps errors into Inertia error bags and returns them with a `422` status or a `303` redirect with flashed errors — exactly as the Inertia protocol specifies.

Features include:
- Single message per field and multiple messages per field
- Named error bags
- [Precognition](/guide/precognition) for real-time validation before form submission

See the [Validation guide](/guide/validation) and [Forms guide](/guide/forms).

## What are Live Props?

Live Props bring real-time data updates to your Inertia pages. The adapter supports:

- **Public, private, and presence channels**
- **Event listeners** for server-pushed updates
- **Throttling** to control update frequency
- Composition with deferred props

See the [Live Props guide](/guide/live-props).

## Is there a quick way to scaffold a new project?

Yes. The project provides **6 Maven archetypes** that generate a fully working app with Contact CRUD, TypeScript, Vite, tests, and an optional native `Dockerfile`:

| Stack | Archetype |
|---|---|
| Spring Boot + Vue 3 | `inertia-spring-vue-archetype` |
| Spring Boot + React 19 | `inertia-spring-react-archetype` |
| Spring Boot + Svelte 5 | `inertia-spring-svelte-archetype` |
| Quarkus + Vue 3 | `inertia-quarkus-vue-archetype` |
| Quarkus + React 19 | `inertia-quarkus-react-archetype` |
| Quarkus + Svelte 5 | `inertia-quarkus-svelte-archetype` |

See the [Starter Kits guide](/guide/starter-kits).

## Is inertiajs-java the official Inertia.js adapter?

It is a **community project** — not officially maintained by the Inertia.js core team. Its v3.11 compatibility is verified by the project's own TCK and E2E matrix (79/79 contract checks, 99/99 official-client interop cells) on every CI push; these are project metrics, not a certification issued by the Inertia.js team.

## How does it compare to building a REST API?

With Inertia.js Java, you write standard Spring MVC or Quarkus controllers that return page objects instead of JSON APIs. There is no REST API to design, no duplicated validation, and no client-side router. The server remains the single source of truth for routing, validation, and persistence — while the frontend enjoys the full reactivity of Vue, React, or Svelte.

| Dimension | SPA + REST API | Inertia.js Java |
|---|---|---|
| Routing | Server + client router | Server only |
| Validation | Duplicated (server + client) | Server only |
| Data layer | API + serializers + clients | Server-side props |
| Auth | Tokens / CORS | Session + CSRF |
| Codebase | Two apps to maintain | One monolith |

## Where do I find the configuration reference?

All 23 `inertia.*` settings with defaults and per-framework availability are documented in the [Configuration reference](/reference/configuration).
