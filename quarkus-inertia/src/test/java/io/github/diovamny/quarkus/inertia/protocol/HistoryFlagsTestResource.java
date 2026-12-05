package io.github.diovamny.quarkus.inertia.protocol;

import java.util.Map;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import io.smallrye.mutiny.Uni;

import io.github.diovamny.quarkus.inertia.api.Inertia;

@Path("/history-test")
public class HistoryFlagsTestResource {

    @Inject
    Inertia inertia;

    @GET
    public Uni<Object> page() {
        return inertia.render("HistoryPage", Map.of());
    }

    @GET
    @Path("clear-on")
    public Uni<Object> clearOn() {
        inertia.clearHistory(true);
        return inertia.render("HistoryPage", Map.of());
    }

    @GET
    @Path("clear-off")
    public Uni<Object> clearOff() {
        inertia.clearHistory(false);
        return inertia.render("HistoryPage", Map.of());
    }

    @GET
    @Path("encrypt-on")
    public Uni<Object> encryptOn() {
        inertia.encryptHistory(true);
        return inertia.render("HistoryPage", Map.of());
    }
}
