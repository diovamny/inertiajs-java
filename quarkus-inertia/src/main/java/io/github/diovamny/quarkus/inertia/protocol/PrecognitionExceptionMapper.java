package io.github.diovamny.quarkus.inertia.protocol;

import java.util.Map;
import jakarta.inject.Inject;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import io.vertx.core.Vertx;

import io.github.diovamny.quarkus.inertia.api.Inertia;
import io.github.diovamny.inertia.core.spi.JsonProvider;

/**
 * Maps a {@link ConstraintViolationException} (thrown by CDI bean
 * validation) into an Inertia precognition response: 422 with the
 * per-field errors wrapped as {@code {"errors": {...}}} and the
 * {@code Precognition: true} header, so the client only sees errors for
 * the fields it asked to validate (see {@code Precognition-Validate-Only}).
 * For regular form submissions the errors are flashed and the client is
 * redirected back to the form, mimicking the Laravel-inertia demo
 * behavior. Precognition visits are recognized before the Inertia gate:
 * the laravel-precognition client sends {@code Precognition: true}
 * without {@code X-Inertia}.
 */
@Provider
@Priority(Priorities.HEADER_DECORATOR + 10)
public class PrecognitionExceptionMapper implements ExceptionMapper<ConstraintViolationException> {

    @Inject
    Inertia inertia;

    @Inject
    JsonProvider jsonProvider;

    @Inject
    io.github.diovamny.quarkus.inertia.config.InertiaConfig config;

    @Override
    public Response toResponse(ConstraintViolationException exception) {
        var ctx = Vertx.currentContext();

        var validateFields = ctx != null
            ? (String) InertiaContextLocals.get(ctx, "inertia-precognition-validate-fields")
            : null;

        var bag = io.github.diovamny.inertia.core.model.ValidationErrors.builder();
        for (var violation : exception.getConstraintViolations()) {
            // P1-5: preserve full propertyPath (`address.city`, nested,
            // indexed); remove ONLY the JAX-RS method/parameter prefix when
            // present; never truncate to the last segment.
            var field = normalizePropertyPath(violation);
            if (validateFields != null && !validateFields.isBlank()
                    && !matchesValidateOnly(validateFields, field)) {
                continue;
            }
            bag.add(field, violation.getMessage());
        }
        var allErrors = config != null && config.validationAllErrors();
        var errors = bag.build().toWireMap(allErrors);

        if (ctx == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                .entity(errors)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .build();
        }

        var isPrecognition = ctx != null && InertiaContextLocals.isTrue(ctx, "inertia-precognition");
        if (isPrecognition) {
            var errorBag = (String) InertiaContextLocals.get(ctx, "inertia-error-bag");
            var body = errorBag != null && !errorBag.isBlank()
                ? Map.of(errorBag, errors)
                : errors;
            var payload = Map.of("errors", body);
            try {
                var json = jsonProvider.toJson(payload);
                return Response.status(422)
                    .entity(json)
                    .type(MediaType.APPLICATION_JSON_TYPE)
                    .header("Precognition", "true")
                    .header("Vary", "Precognition")
                    .build();
            } catch (Exception e) {
                return Response.status(422)
                    .entity(payload)
                    .type(MediaType.APPLICATION_JSON_TYPE)
                    .header("Precognition", "true")
                    .header("Vary", "Precognition")
                    .build();
            }
        }

        var isInertia = ctx != null && InertiaContextLocals.isTrue(ctx, "inertia-request");
        if (!isInertia) {
            return Response.status(Response.Status.BAD_REQUEST)
                .entity(errors)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .build();
        }

        var errorBag = (String) InertiaContextLocals.get(ctx, "inertia-error-bag");
        var errorsToFlash = errorBag != null && !errorBag.isBlank()
            ? Map.of(errorBag, errors)
            : errors;

        inertia.flash("errors", errorsToFlash);
        inertia.flash("_validation", true);

        var referer = (String) InertiaContextLocals.get(ctx, "referer-url");
        var location = (referer != null && !referer.isBlank()) ? referer : "/";
        var method = (String) InertiaContextLocals.get(ctx, "request-method");
        var nonGet = io.github.diovamny.inertia.core.protocol.HttpMethodSemantics
            .supportsInertiaValidation(method);
        var status = nonGet ? Response.Status.SEE_OTHER : Response.Status.FOUND;
        return Response.status(status)
            .header("Location", location)
            .header("Vary", "Accept")
            .build();
    }

    /** Full property path minus a leading JAX-RS `method.parameter` prefix when present. */
    public static String normalizePropertyPath(jakarta.validation.ConstraintViolation<?> violation) {
        var propertyPath = violation.getPropertyPath().toString();
        return stripJaxRsPrefix(propertyPath, violation.getRootBeanClass());
    }

    /** Strip `method.parameter.` prefix when verifiable; never truncate otherwise. */
    private static String stripJaxRsPrefix(String propertyPath, Class<?> rootBeanClass) {
        if (propertyPath == null || propertyPath.isEmpty()) return propertyPath;
        int dot1 = propertyPath.indexOf('.');
        if (dot1 <= 0) return propertyPath;
        int dot2 = propertyPath.indexOf('.', dot1 + 1);   // separator after `parameter`, if nested
        int sep2 = dot2;
        if (sep2 < 0) {
            // `method.parameter.container[0]` without a following dot inside container;
            // can't produce anything shorter; keep verbatim.
            return propertyPath;
        }
        // If `paramName` itself contains `[..]`, dot2 after `.`? handled above.
        var methodName = propertyPath.substring(0, dot1);
        var paramName = propertyPath.substring(dot1 + 1, sep2);
        if (paramName.isEmpty()) return propertyPath;
        if (hasMethodParameter(rootBeanClass, methodName, paramName)) {
            return propertyPath.substring(sep2 + 1);
        }
        return propertyPath;   // no verified JAX-RS prefix; keep full propertyPath
    }

    private static boolean hasMethodParameter(Class<?> rootBeanClass, String methodName, String paramName) {
        if (rootBeanClass == null || methodName.isEmpty()) return false;
        boolean methodMatches = false;
        boolean paramMatches = false;
        boolean paramsKnown = false;
        for (var method : rootBeanClass.getMethods()) {
            if (!method.getName().equals(methodName)) continue;
            methodMatches = true;
            for (var param : method.getParameters()) {
                boolean known = param.isNamePresent();
                paramsKnown |= known;
                if (known && param.getName().equals(paramName)) paramMatches = true;
            }
        }
        // Constructors as well as methods (JAX-RS uses constructor validation rarely)
        for (var constructor : rootBeanClass.getConstructors()) {
            boolean nameMatches = constructor.getName().equals(rootBeanClass.getName())
                || constructor.getName().equals(methodName);   // unlikely; keep broad
            if (!nameMatches) continue;
            // can't correlate constructor name to method name; skip
        }
        if (!methodMatches) {
            // Maybe rootBeanClass reports JAX-RS resource method on a superclass;
            // check declared methods as fallback.
            for (var method : rootBeanClass.getDeclaredMethods()) {
                if (!method.getName().equals(methodName)) continue;
                methodMatches = true;
                for (var param : method.getParameters()) {
                    boolean known = param.isNamePresent();
                    paramsKnown |= known;
                    if (known && param.getName().equals(paramName)) paramMatches = true;
                }
            }
        }
        return methodMatches && (paramMatches || !paramsKnown);
    }

    private boolean matchesValidateOnly(String validateFields, String field) {
        for (var candidate : validateFields.split(",")) {
            if (candidate.trim().equals(field)) return true;
        }
        return false;
    }
}
