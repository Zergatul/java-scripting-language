package com.zergatul.scripting.type;

import com.zergatul.scripting.MethodDescription;
import com.zergatul.scripting.compiler.CompilerContext;
import com.zergatul.scripting.compiler.MethodHandleCache;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.TypeVariable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;

import static org.objectweb.asm.Opcodes.*;

public class NativeMethodReference extends MethodReference implements JavaInvocable {

    private final Method method;
    private final @Nullable SType owner;
    private final JavaTypeContext types;
    private final @Nullable NativeMethodReference inferredFrom;
    private final JavaMethodInference.@Nullable Result inference;

    public NativeMethodReference(Method method) {
        this(method, null);
    }

    NativeMethodReference(Method method, @Nullable SClassType owner) {
        this(method, owner, owner == null ? JavaTypeContext.EMPTY : owner.context());
    }

    NativeMethodReference(Method method, @Nullable SType owner, JavaTypeContext types) {
        this.owner = owner;
        this.types = types;
        this.method = method;
        this.inferredFrom = null;
        this.inference = null;
    }

    private NativeMethodReference(NativeMethodReference original, JavaTypeContext types, JavaMethodInference.@Nullable Result inference) {
        this.method = original.method;
        this.owner = original.owner;
        this.types = types;
        this.inferredFrom = inference == null ? null : original;
        this.inference = inference;
    }

    public @Nullable TypeSignature getOpenResult() {
        if (inference != null) {
            return inference.openResult();
        }
        if (method.getTypeParameters().length == 0) {
            return null;
        }
        TypeSignature result = types.signature(method.getGenericReturnType());
        return result.isClosed() ? null : result;
    }

    public @Nullable TypeSignature getDeferredResult() {
        return inference == null ? getOpenResult() : inference.deferredResult();
    }

    public NativeMethodReference beforeInference() {
        return inferredFrom == null ? this : inferredFrom;
    }

    public record Specialization(NativeMethodReference method, @Nullable BoundViolation violation) {}

    public Specialization specialize(List<SType> arguments) {
        var parameters = method.getTypeParameters();
        if (parameters.length != arguments.size()) {
            throw new IllegalArgumentException("Invalid method type argument count");
        }
        Map<TypeVariable<?>, TypeSignature> bindings = new HashMap<>();
        for (int i = 0; i < parameters.length; i++) {
            bindings.put(parameters[i], TypeSignature.asArgument(TypeSignature.of(arguments.get(i))));
        }
        return specialize(bindings, null);
    }

    public Specialization infer(List<SType> arguments) {
        return infer(arguments, (index, target) -> List.of());
    }

    public Specialization infer(List<SType> arguments, BiFunction<Integer, SFunctionalInterface, List<SType>> lambdaReturns) {
        return infer(arguments, null, lambdaReturns);
    }

    public Specialization infer(
            List<SType> arguments, @Nullable SType expected,
            BiFunction<Integer, SFunctionalInterface, List<SType>> lambdaReturns
    ) {
        return infer(arguments, Map.of(), expected, lambdaReturns);
    }

    public Specialization infer(
            List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            BiFunction<Integer, SFunctionalInterface, List<SType>> lambdaReturns
    ) {
        return infer(arguments, deferred, expected, lambdaReturns, null);
    }

    public Specialization infer(
            List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            BiFunction<Integer, SFunctionalInterface, List<SType>> callbackReturns, @Nullable ArgumentResolver resolver
    ) {
        return infer(arguments, deferred, expected, CallbackResolver.fixed(callbackReturns), resolver);
    }

    public Specialization infer(
            List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            CallbackResolver callbackReturns, @Nullable ArgumentResolver resolver
    ) {
        var result = JavaMethodInference.infer(method, types, arguments, deferred, expected, callbackReturns, resolver);
        return specialize(result.bindings(), result);
    }

    private Specialization specialize(Map<TypeVariable<?>, TypeSignature> bindings, JavaMethodInference.@Nullable Result inference) {
        if (bindings.isEmpty()) {
            return new Specialization(this, null);
        }
        var parameters = method.getTypeParameters();
        var context = types.withArguments(parameters, bindings);
        var candidate = new NativeMethodReference(this, context, inference);
        return new Specialization(candidate, context.checkTypeArguments(parameters));
    }

    public boolean requiresBridge() {
        SType type = owner instanceof SCustomType custom ? custom.javaType() : owner;
        return type instanceof SClassType clazz && clazz.getSignature() != null &&
                (!getReturn().hasErasure(method.getReturnType()) || !hasSameErasedParameters(getParameterTypes()));
    }

    @Override
    public boolean hasSameErasedParameters(List<SType> parameters) {
        // The JVM dispatches using the declaration, before substituting class arguments.
        Class<?>[] erased = method.getParameterTypes();
        if (erased.length != parameters.size()) {
            return false;
        }
        for (int i = 0; i < erased.length; i++) {
            if (!parameters.get(i).hasErasure(erased[i])) {
                return false;
            }
        }
        return true;
    }

    public Method getUnderlying() {
        return method;
    }

    @Override
    public SType getOwner() {
        return owner != null ? owner : SType.fromJavaType(method.getDeclaringClass());
    }

    @Override
    public String getName() {
        return method.getName();
    }

    @Override
    public SType getReturn() {
        return types.read(method.getGenericReturnType(), method.getReturnType());
    }

    @Override
    public List<MethodParameter> getParameters() {
        return types.parameters(method);
    }

    @Override
    public Optional<String> getDescription() {
        MethodDescription description = method.getAnnotation(MethodDescription.class);
        return description != null ? Optional.of(description.value()) : Optional.empty();
    }

    @Override
    public Visibility getVisibility() {
        if (Modifier.isPublic(method.getModifiers())) {
            return Visibility.PUBLIC;
        } else if (Modifier.isProtected(method.getModifiers())) {
            return Visibility.PROTECTED;
        } else {
            return Visibility.PRIVATE;
        }
    }

    @Override
    public boolean isVirtual() {
        return !Modifier.isFinal(method.getModifiers());
    }

    @Override
    public boolean isAbstract() {
        return Modifier.isAbstract(method.getModifiers());
    }

    @Override
    public boolean isFinal() {
        return Modifier.isFinal(method.getModifiers());
    }

    @Override
    public boolean isStatic() {
        return Modifier.isStatic(method.getModifiers());
    }

    @Override
    public void compileInvoke(MethodVisitor visitor, CompilerContext context, Runnable compileArguments) {
        if (isStatic()) {
            compileInvoke(visitor, compileArguments, INVOKESTATIC);
        } else {
            int opcode = method.getDeclaringClass().isInterface() ? INVOKEINTERFACE : INVOKEVIRTUAL;
            compileInvoke(visitor, compileArguments, opcode);
        }
    }

    @Override
    public void compileBaseInvoke(MethodVisitor visitor, CompilerContext context, Runnable compileArguments) {
        compileInvoke(visitor, compileArguments, INVOKESPECIAL);
    }

    @Override
    public void compileMethodHandleInvoke(MethodVisitor visitor, CompilerContext context, Runnable compileArguments) {
        String methodHandleFieldName = context.createCachedPrivateMethodHandle(this);
        visitor.visitFieldInsn(
                GETSTATIC,
                MethodHandleCache.INTERNAL_NAME,
                methodHandleFieldName,
                Type.getDescriptor(MethodHandle.class));
        compileArguments.run();

        MethodType erased = MethodType.methodType(method.getReturnType(), method.getParameterTypes());
        if (!isStatic()) {
            erased = erased.insertParameterTypes(0, method.getDeclaringClass());
        }
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(MethodHandle.class),
                "invokeExact",
                erased.toMethodDescriptorString(),
                false);
        JavaTypeContext.castResult(visitor, method.getReturnType(), getReturn());
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof NativeMethodReference other) {
            return other.method.equals(method);
        } else {
            return false;
        }
    }

    private void compileInvoke(MethodVisitor visitor, Runnable compileArguments, int opcode) {
        compileArguments.run();
        // TODO: A public subclass can expose Hidden<String>.id(T) via a visibility
        // bridge. Invoking the specialized method through its package-private
        // declaring class can throw IllegalAccessError from generated scripts.
        visitor.visitMethodInsn(
                opcode,
                Type.getInternalName(method.getDeclaringClass()),
                method.getName(),
                Type.getMethodDescriptor(method),
                method.getDeclaringClass().isInterface());
        JavaTypeContext.castResult(visitor, method.getReturnType(), getReturn());
    }
}