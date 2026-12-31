package com.zergatul.scripting.type;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BiFunction;

/** Java calls that can participate in argument and target type inference. */
public interface JavaInvocable extends Invocable {

    record BoundViolation(int index, String parameter, SType argument, SType bound) {}

    @FunctionalInterface
    interface ArgumentResolver {
        @Nullable SType resolve(int index, SType target);
    }

    record CallbackReturn(SType type, @Nullable TypeSignature open) {
        public CallbackReturn(SType type) {
            this(type, null);
        }
    }

    @FunctionalInterface
    interface CallbackResolver {
        List<CallbackReturn> resolve(int index, SFunctionalInterface target, @Nullable SType expectedReturn);

        static CallbackResolver fixed(BiFunction<Integer, SFunctionalInterface, List<SType>> returns) {
            return (index, target, expected) -> returns.apply(index, target).stream().map(CallbackReturn::new).toList();
        }
    }

    JavaInvocable beforeInference();

    @Nullable TypeSignature getOpenResult();

    // A nested argument can complete the result, yet a different target
    // from an enclosing invocation can still change that specialization.
    @Nullable TypeSignature getDeferredResult();
}