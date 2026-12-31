package com.zergatul.scripting.type;

import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.TypeVariable;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import static org.objectweb.asm.Opcodes.INVOKESPECIAL;

public class NativeConstructorReference extends ConstructorReference implements JavaInvocable {

    private final Constructor<?> constructor;
    private final @Nullable SClassType owner;
    private final JavaTypeContext types;
    private final @Nullable NativeConstructorReference inferredFrom;
    private final JavaMethodInference.@Nullable Result inference;

    public NativeConstructorReference(Constructor<?> constructor) {
        this(constructor, null);
    }

    NativeConstructorReference(Constructor<?> constructor, @Nullable SClassType owner) {
        this.constructor = constructor;
        this.owner = owner;
        this.types = owner == null ? JavaTypeContext.EMPTY : owner.context();
        this.inferredFrom = null;
        this.inference = null;
    }

    private NativeConstructorReference(
            NativeConstructorReference original, @Nullable SClassType owner, JavaTypeContext types, JavaMethodInference.Result inference
    ) {
        this.constructor = original.constructor;
        this.owner = owner;
        this.types = types;
        this.inferredFrom = original;
        this.inference = inference;
    }

    public NativeConstructorReference beforeInference() {
        return inferredFrom == null ? this : inferredFrom;
    }

    public int getParameterCount() {
        return constructor.getParameterCount();
    }

    public boolean canInferTypeArguments() {
        // A raw class erases its constructors' own type parameters too.
        return constructor.getTypeParameters().length > 0 &&
                (constructor.getDeclaringClass().getTypeParameters().length == 0 ||
                        owner != null && owner.getSignature() != null);
    }

    public @Nullable TypeSignature getOpenResult() {
        return inference == null ? null : inference.openResult();
    }

    public @Nullable TypeSignature getDeferredResult() {
        return inference == null ? null : inference.deferredResult();
    }

    public record Specialization(NativeConstructorReference constructor, @Nullable BoundViolation violation) {}

    public Specialization infer(
            boolean diamond, List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            BiFunction<Integer, SFunctionalInterface, List<SType>> lambdaReturns
    ) {
        return infer(diamond, arguments, deferred, expected, lambdaReturns, null);
    }

    public Specialization infer(
            boolean diamond, List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            BiFunction<Integer, SFunctionalInterface, List<SType>> callbackReturns, @Nullable ArgumentResolver resolver
    ) {
        return infer(diamond, arguments, deferred, expected, CallbackResolver.fixed(callbackReturns), resolver);
    }

    public Specialization infer(
            boolean diamond, List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            CallbackResolver callbackReturns, @Nullable ArgumentResolver resolver
    ) {
        if (diamond) {
            return inferDiamond(arguments, deferred, expected, callbackReturns, resolver);
        }

        // The owner is already fixed. Only the constructor's own variables
        // participate, but their bounds can refer to the owner's arguments.
        var variables = constructor.getTypeParameters();
        var result = JavaMethodInference.infer(constructor, variables, types, TypeSignature.of(getOwner()),
                arguments, deferred, null, callbackReturns, resolver);
        var context = types.withArguments(variables, result.bindings());
        return new Specialization(new NativeConstructorReference(this, owner, context, result),
                context.checkTypeArguments(variables));
    }

    public Specialization inferDiamond(
            List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            BiFunction<Integer, SFunctionalInterface, List<SType>> lambdaReturns
    ) {
        return inferDiamond(arguments, deferred, expected, CallbackResolver.fixed(lambdaReturns), null);
    }

    private Specialization inferDiamond(
            List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            CallbackResolver callbackReturns, @Nullable ArgumentResolver resolver
    ) {
        Class<?> raw = constructor.getDeclaringClass();
        var parameters = raw.getTypeParameters();
        // Constructor variables and class variables can have the same name.
        // Both participate in inference, only the class variables escape.
        var variables = Stream.concat(Arrays.stream(parameters), Arrays.stream(constructor.getTypeParameters()))
                .toArray(TypeVariable<?>[]::new);
        var output = new TypeSignature.Parameterized(raw, null,
                Arrays.stream(parameters).<TypeSignature>map(TypeSignature.Variable::new).toList());
        var result = JavaMethodInference.infer(constructor, variables, JavaTypeContext.EMPTY, output,
                arguments, deferred, expected, callbackReturns, resolver);
        var context = JavaTypeContext.EMPTY.withArguments(variables, result.bindings());
        var type = (SClassType) context.substitute(output).toType();
        return new Specialization(new NativeConstructorReference(this, type, context, result),
                context.checkTypeArguments(variables));
    }

    @Override
    public SType getOwner() {
        return owner != null ? owner : SType.fromJavaType(constructor.getDeclaringClass());
    }

    @Override
    public Visibility getVisibility() {
        if (Modifier.isPublic(constructor.getModifiers())) {
            return Visibility.PUBLIC;
        } else if (Modifier.isProtected(constructor.getModifiers())) {
            return Visibility.PROTECTED;
        } else {
            return Visibility.PRIVATE;
        }
    }

    public void compileInvoke(MethodVisitor visitor) {
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(constructor.getDeclaringClass()),
                "<init>",
                Type.getConstructorDescriptor(constructor),
                false);
    }

    public List<MethodParameter> getParameters() {
        return types.parameters(constructor);
    }

    public List<SType> getParameterTypes() {
        return getParameters().stream().map(MethodParameter::type).toList();
    }
}