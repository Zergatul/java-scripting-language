package com.zergatul.scripting.type;

import org.jspecify.annotations.Nullable;

/** Java calls that can participate in argument and target type inference. */
public interface JavaInvocable extends Invocable {

    record BoundViolation(int index, String parameter, SType argument, SType bound) {}

    @FunctionalInterface
    interface ArgumentResolver {
        @Nullable SType resolve(int index, SType target);
    }

    JavaInvocable beforeInference();

    @Nullable TypeSignature getOpenResult();

    // A nested argument can complete the result, yet a different target
    // from an enclosing invocation can still change that specialization.
    @Nullable TypeSignature getDeferredResult();
}