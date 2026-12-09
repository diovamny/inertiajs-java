package io.github.diovamny.quarkus.inertia.reactive;

import java.math.BigInteger;
import java.util.Map;

import jakarta.inject.Inject;

import io.quarkus.vertx.web.Route;
import io.quarkus.vertx.web.RouteBase;
import io.vertx.ext.web.RoutingContext;

import io.github.diovamny.quarkus.inertia.api.Inertia;

/** Reactive-route BigInt probe for PROTO-060..062 (Quarkus Reactive only; not reusing REST evidence). */
@RouteBase(path = "/bigint-reactive")
public class BigIntReactiveRouteResource {

    /** BigInteger beyond `2^53 - 1` / JavaScript safe integer precision. */
    public static final BigInteger HUGE = new BigInteger("9007199254740993");   // 2^53 + 1

    @Inject
    Inertia inertia;

    @Route(path = "default")
    public void defaultPage(RoutingContext rc) {
        inertia.renderVertx(rc, "BigIntPage", props());
    }

    @Route(path = "opt-in")
    public void optIn(RoutingContext rc) {
        inertia.preserveBigIntegers(true);
        inertia.renderVertx(rc, "BigIntPage", props());
    }

    @Route(path = "opt-out")
    public void optOut(RoutingContext rc) {
        inertia.preserveBigIntegers(false);
        inertia.renderVertx(rc, "BigIntPage", props());
    }

    private static Map<String, Object> props() {
        return Map.of("id", HUGE, "safe", BigInteger.valueOf(42));
    }
}
