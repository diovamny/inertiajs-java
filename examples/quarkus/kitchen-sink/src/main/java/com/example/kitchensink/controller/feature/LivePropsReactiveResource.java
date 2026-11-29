package com.example.kitchensink.controller.feature;

import java.util.Map;

import jakarta.inject.Inject;
import io.quarkus.vertx.web.Route;
import io.quarkus.vertx.web.Route.HttpMethod;
import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Uni;

import com.example.kitchensink.service.StockSimulator;
import io.github.diovamny.inertia.core.model.LiveChannel;
import io.github.diovamny.inertia.core.model.LivePropListener;
import io.github.diovamny.quarkus.inertia.api.Inertia;

/**
 * Reactive Routes twin of {@link LivePropsController}. The same
 * {@code Features/LiveProps/Index} page is served through {@code @Route} so
 * {@code e2e/live-props-contracts.spec.ts} can certify the Vue/quarkus-reactive
 * cell with the exact same browser scenario as the JAX-RS and Spring cells.
 */
public class LivePropsReactiveResource {

    private static final int THROTTLE_MS = 2000;

    @Inject
    Inertia inertia;

    @Inject
    StockSimulator stock;

    @Blocking
    @Route(path = "/features/live-props-rx", methods = HttpMethod.GET)
    public Uni<Object> index() {
        inertia.live("stockCount", () -> Uni.createFrom().item((Object) stock.current()),
            THROTTLE_MS,
            new LivePropListener(LiveChannel.privateChannel("inventory"), "StockUpdated"));
        return inertia.render("Features/LiveProps/Index", Map.of(
            "channelName", "inventory",
            "channelType", "private",
            "throttleMs", THROTTLE_MS));
    }

    @Blocking
    @Route(path = "/api/simulate-stock-update-rx", methods = HttpMethod.POST)
    public Uni<Object> simulate() {
        stock.increment();
        return inertia.redirect("/features/live-props-rx");
    }
}
