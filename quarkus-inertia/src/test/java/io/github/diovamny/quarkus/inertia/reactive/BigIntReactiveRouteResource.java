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

    /** A02.1: exact digits across the JS-safe boundary, in lists/maps/negatives. */
    @Route(path = "boundaries")
    public void boundaries(RoutingContext rc) {
        inertia.preserveBigIntegers(true);
        var values = new java.util.LinkedHashMap<String, Object>();
        values.put("maxSafe", BigInteger.valueOf(9_007_199_254_740_991L));   // 2^53 - 1
        values.put("boundary", BigInteger.valueOf(9_007_199_254_740_992L));  // 2^53
        values.put("aboveBoundary", new BigInteger("9007199254740993"));    // 2^53 + 1
        values.put("minSafe", BigInteger.valueOf(-9_007_199_254_740_991L));
        values.put("minBoundary", BigInteger.valueOf(-9_007_199_254_740_992L));
        values.put("belowMinBoundary", new BigInteger("-9007199254740993"));
        values.put("safe", BigInteger.valueOf(42));
        values.put("list", java.util.List.of(
            BigInteger.valueOf(1),
            BigInteger.valueOf(9_007_199_254_740_992L),
            new BigInteger("-9007199254740993")));
        values.put("nested", Map.of("total", new BigInteger("9007199254740993"),
            "label", "x"));
        inertia.renderVertx(rc, "BigIntPage", values);
    }

    private static Map<String, Object> props() {
        return Map.of("id", HUGE, "safe", BigInteger.valueOf(42));
    }
}
