package io.github.diovamny.quarkus.inertia.flash;

import java.util.Map;

import io.smallrye.mutiny.Uni;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import io.github.diovamny.quarkus.inertia.api.Inertia;

/**
 * A04.1 on the Quarkus REST path: forgetFlashed removes the named flash
 * values, keeps the others and never touches validation errors.
 */
@Path("/flash-forget")
public class ForgetFlashedTestResource {

    @Inject
    Inertia inertia;

    /** Seed three messages into the session flash (chained: next page). */
    @GET
    @Path("/many")
    public Uni<Object> flashMany() {
        return inertia.render("FlashPage", Map.of())
            .flash("one", "primero")
            .flash("two", "segundo")
            .flash("three", "tercero");
    }

    /** Forget the named keys, then render so the rest is delivered once. */
    @GET
    @Path("/forget")
    public Uni<Object> forget(@QueryParam("keys") java.util.List<String> keys) {
        if (keys != null && !keys.isEmpty()) {
            inertia.forgetFlashed(keys.toArray(new String[0]));
        }
        return inertia.render("FlashPage", Map.of());
    }

    /** Render without forgetting anything. */
    @GET
    @Path("/all")
    public Uni<Object> all() {
        return inertia.render("FlashPage", Map.of());
    }
}
