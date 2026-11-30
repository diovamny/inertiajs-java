# Props Security: JPA Entities and Guardrails

Inertia Java adapters serialize the resolved props map into the page object.
That map is a **view boundary**, not a persistence boundary. Passing an entity
managed by JPA/Hibernate directly into `inertia.render(...)` is a production
hazard.

## Why there is no automatic entity filter

Neither Inertia Laravel nor Inertia Rails rewrites model attributes before
sending them to the client. The Java adapters follow the same rule: **no
silent filtering**. A magic filter would hide fields the frontend actually
needs, couple the web layer to the ORM lifecycle, and add reflection cost to
every request.

Instead, the adapters provide **diagnostic guardrails** that warn or fail fast,
plus first-class DTO patterns.

## Risks of raw entities in props

| Risk | Symptom |
|---|---|
| N+1 lazy loading under Open Session in View | 100 users → 100+ extra SQL queries during JSON serialization |
| `LazyInitializationException` without OSIV | HTTP 500 after the session is closed |
| Excessive data exposure (OWASP API3) | `passwordHash`, `totpSecret`, `deletedAt`, tenant IDs in `data-page` |
| Bidirectional relation cycles | `JsonMappingException: Infinite recursion` |
| Hibernate proxy metadata | `hibernateLazyInitializer` / `byteBuddyInterceptor` in the payload |

## Diagnostic guardrail

Both adapters expose the same property:

```properties
inertia.guardrails.jpa.mode=warn   # default; logs [INERTIA-JPA-001]
inertia.guardrails.jpa.mode=error  # throws InertiaJpaSerializationException
inertia.guardrails.jpa.mode=disabled
```

Both adapters also expose the same traversal options:

```properties
inertia.guardrails.jpa.depth=shallow     # or recursive
inertia.guardrails.jpa.max-depth=5       # 1-10, recursive only
inertia.guardrails.jpa.collection-sample-limit=5  # 1-100, recursive only
```

Behavior:

- Both adapters inspect **after all props have been resolved** — deferred,
  optional and live props included — and immediately before the `PageObject`
  is created. An entity produced by a `Supplier` cannot bypass the guardrail.
- With `depth=shallow` (default) the inspection checks the **top-level props
  map** and samples the **first element** of a collection or array: O(K) per
  page, where K is the number of root prop keys.
- With `depth=recursive` it walks nested maps, collections, arrays and Java
  record components up to `max-depth`, sampling at most
  `collection-sample-limit` elements per collection. Cycles are detected by
  object identity.
- An uninitialized Hibernate `PersistentCollection` is reported immediately;
  the guardrail never calls `iterator()`, `size()` or `toArray()` on it, so it
  cannot cause N+1 queries or `LazyInitializationException`.
- Detection uses canonical annotation FQCNs (`Entity`, `Table`,
  `MappedSuperclass`, `Embeddable`) across the class hierarchy and typed
  Hibernate interfaces, not fragile class-name heuristics.
- `warn` emits `[INERTIA-JPA-001]` with remediation advice and still renders.
- `error` throws `InertiaJpaSerializationException` before serialization; CI
  and tests fail fast.
- `disabled` is a single boolean comparison.
- `inertia-core` has no JPA/Hibernate dependency. Detection is conditional on
  those classes being present, so JDBC, jOOQ, MongoDB and R2DBC apps pay
  nothing.

Spring Boot additionally logs `[INERTIA-DIAG-002]` at startup when
`spring.jpa.open-in-view=true` (the Spring default) and JPA is on the
class-path. Set `spring.jpa.open-in-view=false` in high-throughput services.

Jackson differences are handled by the framework, not by the guardrail:
Spring Boot 4 uses Jackson 3 (`tools.jackson`), Quarkus 3 uses Jackson 2
(`com.fasterxml.jackson`). The guardrail works on the props map before either
serializer runs.

## Recommended patterns

### 1. Java 21 records

```java
public record UserSummaryDto(Long id, String name, String role) {
    public static UserSummaryDto from(User entity) {
        return new UserSummaryDto(entity.getId(), entity.getName(),
            entity.getRole() != null ? entity.getRole().getName() : "USER");
    }
}

@GetMapping("/users")
public Object index() {
    var users = userRepository.findAll().stream().map(UserSummaryDto::from).toList();
    return inertia.render("Users/Index", Map.of("users", users));
}
```

### 2. Spring Data interface projections

```java
public interface UserSummaryProjection {
    Long getId();
    String getName();
}

public interface UserRepository extends JpaRepository<User, Long> {
    List<UserSummaryProjection> findAllProjectedBy();
}
```

Only the projected columns are read: no sensitive column, no lazy relation.

### 3. Constructor expressions / Panache projections

```java
@Query("SELECT new com.example.dto.UserTableDto(u.id, u.name) FROM User u")
List<UserTableDto> findTableSummaries();
```

```java
PanacheQuery<UserDto> query = User.find("role", "ADMIN").project(UserDto.class);
return inertia.render("Users/Index", Map.of("users", query.list()));
```

### 4. `ProvidesInertiaProperties` for context-aware DTOs

```java
public record UserDetailDto(Long id, String name,
        Supplier<List<OrderDto>> ordersSupplier) implements ProvidesInertiaProperties {

    @Override
    public Map<String, Object> toInertiaProperties(RenderContext context) {
        var props = new LinkedHashMap<String, Object>();
        props.put("id", id);
        props.put("name", name);
        if (context.isPropRequested("orders")) {
            props.put("orders", ordersSupplier.get());
        }
        return props;
    }
}
```

This keeps lazy relations out of full visits and resolves them only for the
partial reload that requests them.

## Checklist

- [ ] No `@Entity` or Hibernate proxy reaches `inertia.render(...)`.
- [ ] DTOs/records/projections expose only fields the client needs.
- [ ] `spring.jpa.open-in-view=false` in production services.
- [ ] `inertia.guardrails.jpa.mode=error` in CI/test profiles.
- [ ] `inertia.guardrails.jpa.depth=recursive` when props contain nested DTOs.
- [ ] Bidirectional relations are mapped explicitly, never serialized whole.
- [ ] Write paths use `PrecognitionGuard.assertMutationsAllowed()` where relevant.
