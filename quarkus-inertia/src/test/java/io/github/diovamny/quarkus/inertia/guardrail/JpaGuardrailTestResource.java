package io.github.diovamny.quarkus.inertia.guardrail;

import java.util.Map;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import io.smallrye.mutiny.Uni;

import io.github.diovamny.quarkus.inertia.api.Inertia;
import jakarta.persistence.Entity;

/** Endpoints whose prop values are only produced after lazy resolution. */
@Path("/jpa-guardrail-test")
public class JpaGuardrailTestResource {

    @Entity
    public static class RawEntity {
    }

    @Inject
    Inertia inertia;

    @GET
    @Path("deferred")
    public Uni<Object> deferred() {
        return ((io.github.diovamny.quarkus.inertia.api.InertiaRender)
            inertia.render("JpaGuardPage", Map.of("safe", "yes")))
            .defer("default", "entity", () -> Uni.createFrom().item((Object) new RawEntity()));
    }

    @GET
    @Path("live")
    public Uni<Object> live() {
        inertia.live("entity", () -> Uni.createFrom().item((Object) new RawEntity()));
        return inertia.render("JpaGuardPage", Map.of("safe", "yes"));
    }
}
