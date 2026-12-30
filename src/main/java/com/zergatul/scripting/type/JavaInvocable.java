package com.zergatul.scripting.type;

import org.jspecify.annotations.Nullable;

/** Java calls that can participate in argument and target type inference. */
public interface JavaInvocable extends Invocable {

    record BoundViolation(int index, String parameter, SType argument, SType bound) {}

    JavaInvocable beforeInference();

    @Nullable TypeSignature getOpenResult();
}