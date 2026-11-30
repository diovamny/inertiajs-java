# Handling large datasets

An Inertia page object is serialized into the initial HTML and into every JSON
visit. A large payload slows down the browser and can hit
`inertia.max-page-bytes` (32 MiB by default), which answers `413`. The adapter
warns early at `inertia.page-size-warning-bytes` (2 MiB by default) with
`[INERTIA-PERF-WARN]` and records `inertia.page.size.bytes` /
`inertia.page.oversized.total` in Micrometer.

## 1. Paginate at the source

Spring Data:

```java
@GetMapping("/users")
public Object index(@RequestParam(defaultValue = "0") int page) {
    var slice = userRepository.findAll(PageRequest.of(page, 25));
    return inertia.render("Users/Index", Map.of(
        "users", slice.getContent().stream().map(UserDto::from).toList(),
        "total", slice.getTotalElements(),
        "page", page));
}
```

Quarkus Panache:

```java
var query = User.findAll().page(Page.of(page, 25));
return inertia.render("Users/Index", Map.of(
    "users", query.list().stream().map(UserDto::from).toList(),
    "total", query.count()));
```

Never send a whole table just to render the first screen.

## 2. Defer heavy work

```java
return inertia.render("Analytics/Dashboard", Map.of(
    "kpis", kpiService.summary(),
    "heavyReports", inertia.defer("reports", () -> reportService.loadDetailedAuditLogs())));
```

The initial visit omits `heavyReports`; the client fetches it after mount.

## 3. Lazy props for partial reloads

Use `inertia.optional(...)` / `defer(...)` so an expensive prop is computed only
when the client asks for it with `only: ['heavyReports']`.

## 4. Infinite scroll with merge props

Send only the new chunk and let the v3 client merge it locally:

```java
return inertia.render("Feed/Index", Map.of(
    "posts", inertia.merge(postsPage.getContent())));
```

Configure `matchPropsOn` when merging lists of objects with ids:
`inertia.merge("posts", posts, true, "id")`.

## 5. JPA entities are not DTOs

Raw `@Entity` values in props cause lazy-loading cascades, N+1 queries and
sensitive-field leaks. Use records or projections, and keep
`inertia.guardrails.jpa.mode=error` in CI. See
[Props Security](props-security-guide.md).

## Operational guidance

```properties
inertia.max-page-bytes=33554432          # hard limit, 413 beyond it
inertia.page-size-warning-bytes=2097152  # early warning, -1 disables
```

- Alert when the p95 of `inertia.page.size.bytes` exceeds your budget.
- In `dev`/`test`, JSON responses carry `X-Inertia-Page-Bytes`.
- Treat repeated warnings as a signal to paginate or defer, not to raise the
  hard limit.
