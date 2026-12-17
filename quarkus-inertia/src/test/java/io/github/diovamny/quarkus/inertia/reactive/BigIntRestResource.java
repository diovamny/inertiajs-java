package io.github.diovamny.quarkus.inertia.reactive;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.smallrye.mutiny.Uni;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import io.github.diovamny.quarkus.inertia.api.Inertia;

/**
 * A02.1: BigInt boundaries on the Quarkus REST (JAX-RS) path, so the exact
 * digits across the JS-safe boundary are evidenced on that transport too
 * (Reactive Routes has its own probe).
 */
@Path("/bigint-rest")
public class BigIntRestResource {

    @Inject
    Inertia inertia;

    @GET
    @Path("/boundaries")
    public Uni<Object> boundaries() {
        inertia.preserveBigIntegers(true);
        var values = new LinkedHashMap<String, Object>();
        values.put("maxSafe", BigInteger.valueOf(9_007_199_254_740_991L));   // 2^53 - 1
        values.put("boundary", BigInteger.valueOf(9_007_199_254_740_992L));  // 2^53
        values.put("aboveBoundary", new BigInteger("9007199254740993"));    // 2^53 + 1
        values.put("minSafe", BigInteger.valueOf(-9_007_199_254_740_991L));
        values.put("minBoundary", BigInteger.valueOf(-9_007_199_254_740_992L));
        values.put("belowMinBoundary", new BigInteger("-9007199254740993"));
        values.put("safe", BigInteger.valueOf(42));
        values.put("list", List.of(
            BigInteger.valueOf(1),
            BigInteger.valueOf(9_007_199_254_740_992L),
            new BigInteger("-9007199254740993")));
        values.put("nested", Map.of("total", new BigInteger("9007199254740993"),
            "label", "x"));
        return inertia.render("BigIntPage", values);
    }
}
