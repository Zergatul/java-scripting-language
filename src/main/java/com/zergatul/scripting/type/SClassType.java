package com.zergatul.scripting.type;

import com.zergatul.scripting.Getter;
import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.ScriptApi;
import com.zergatul.scripting.Setter;
import com.zergatul.scripting.type.TypeSignature.Parameterized;
import com.zergatul.scripting.type.operation.BinaryOperation;
import com.zergatul.scripting.type.operation.CastOperation;
import com.zergatul.scripting.type.operation.UnaryOperation;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.*;
import java.util.*;

public class SClassType extends SReferenceType {

    private final Class<?> clazz;
    private final JavaTypeContext context;
    private final @Nullable SFunctionalInterface callableType;
    private final @Nullable Parameterized signature;

    protected SClassType(Class<?> clazz) {
        this(clazz, null);
    }

    private SClassType(Class<?> clazz, @Nullable SFunctionalInterface callableType) {
        this.clazz = clazz;
        this.callableType = callableType;
        this.signature = null;
        this.context = JavaTypeContext.EMPTY;
    }

    SClassType(Parameterized signature) {
        this(signature, false);
    }

    // An open Java signature still provides bounds for member and callback
    // lookup. Keep raw identity until type arguments have been inferred.
    SClassType(Parameterized signature, boolean erased) {
        this.clazz = signature.rawType();
        this.signature = erased ? null : signature;
        this.context = JavaTypeContext.of(signature);
        this.callableType = null;
    }

    @Override
    public SClassType capture() {
        return signature != null && context.hasCaptures() ? new SClassType(signature) : this;
    }

    // A retry observes the same argument expression. Preserve its independent
    // wildcard captures, e.g. the accumulator in Collector<T, ?, List<T>>.
    // A bound depending on another argument may have changed during inference.
    public SClassType captureForRetry(SType previous) {
        if (!context.hasCaptures() || signature == null || !(previous instanceof SClassType original) ||
                original.signature == null || clazz != original.clazz) {
            return capture();
        }
        var parameters = clazz.getTypeParameters();
        var arguments = new ArrayList<>(signature.arguments());
        for (int i = 0; i < parameters.length; i++) {
            var bounds = parameters[i].getBounds();
            if (arguments.get(i) instanceof TypeSignature.Wildcard wildcard && wildcard.isUnbounded() &&
                    wildcard.equals(original.signature.arguments().get(i)) &&
                    bounds.length == 1 && bounds[0] == Object.class) {
                arguments.set(i, TypeSignature.of(original.context.argument(parameters[i])));
            }
        }
        return new SClassType(new Parameterized(clazz, signature.owner(), arguments));
    }

    JavaTypeContext context() {
        return context;
    }

    public @Nullable Parameterized getSignature() {
        return signature;
    }

    public @Nullable SFuture asFuture() {
        return signature != null && clazz == java.util.concurrent.CompletableFuture.class ?
                (SFuture) JavaTypeContext.project(signature) : null;
    }

    boolean hasProjectedCallableType() {
        return callableType != null;
    }

    public static SClassType create(Class<?> clazz) {
        return create(clazz, null);
    }

    public static SClassType create(Class<?> clazz, @Nullable SFunctionalInterface callableType) {
        if (clazz == Object.class) {
            return SJavaObject.instance;
        } else {
            return new SClassType(clazz, callableType);
        }
    }

    @Override
    public Class<?> getJavaClass() {
        return this.clazz;
    }

    @Override
    public List<UnaryOperation> getUnaryOperations() {
        SBoxedType boxed = SBoxedType.forClass(clazz);
        return boxed != null ? boxed.getUnaryOperations(this) : super.getUnaryOperations();
    }

    @Override
    public List<BinaryOperation> getBinaryOperations() {
        SBoxedType boxed = SBoxedType.forClass(clazz);
        return boxed != null ? boxed.getBinaryOperations(this) : super.getBinaryOperations();
    }

    @Override
    public List<CastOperation> getImplicitCasts() {
        SBoxedType boxed = SBoxedType.forClass(clazz);
        return boxed != null ? boxed.getImplicitCasts() : super.getImplicitCasts();
    }

    @Override
    public boolean isAbstract() {
        return Modifier.isAbstract(clazz.getModifiers());
    }

    @Override
    public boolean isInterface() {
        return clazz.isInterface();
    }

    @Override
    public boolean isInstanceOf(SType other) {
        if (other instanceof SDeclaredType) {
            return false;
        }
        return super.isInstanceOf(other);
    }

    @Override
    public boolean isAssignableFrom(SType other) {
        if (other instanceof SArrayType) {
            return clazz.isAssignableFrom(Object[].class);
        }
        if (signature == null) {
            return super.isAssignableFrom(other);
        }
        if (other instanceof SDeclaredType declared) {
            return declared.isInstanceOf(this);
        }
        if (other.isSyntheticType() || !clazz.isAssignableFrom(other.getJavaClass())) {
            return false;
        }
        return accepts(javaView(other).asSupertype(clazz));
    }

    static SClassType javaView(SType other) {
        return switch (other) {
            case SClassType type -> type;
            case SFuture future -> future.javaType();
            case SCustomType custom -> custom.javaType();
            default -> create(other.getJavaClass());
        };
    }

    // Concrete arguments are invariant. A wildcard accepts a range of arguments.
    private boolean accepts(SClassType type) {
        Parameterized source = type.signature;
        if (signature == null || signature.equals(source)) {
            return true;
        }
        if (source == null) {
            return signature.owner() == null && signature.arguments().stream().allMatch(a ->
                    a instanceof TypeSignature.Wildcard w && w.isUnbounded());
        }
        return containsArguments(signature, source, type.context);
    }

    private static boolean containsArguments(Parameterized target, Parameterized source, JavaTypeContext context) {
        if (target.owner() == null ? source.owner() != null :
                source.owner() == null || !containsArguments(target.owner(), source.owner(), context)) {
            return false;
        }
        var parameters = target.rawType().getTypeParameters();
        for (int i = 0; i < parameters.length; i++) {
            TypeSignature expected = target.arguments().get(i);
            TypeSignature actual = source.arguments().get(i);
            if (sameArgument(expected, actual)) {
                continue;
            }
            if (!(expected instanceof TypeSignature.Wildcard wildcard)) {
                if (!(context.argument(parameters[i]) instanceof JavaTypeContext.CapturedType capture)) {
                    return false;
                }
                // Invariant T can stand for this particular argument's capture.
                if (expected instanceof TypeSignature.Concrete c && c.type() == capture) {
                    continue;
                }
                TypeSignature exact = capture.exactArgument();
                if (exact == null || !sameArgument(expected, exact)) {
                    return false;
                }
                continue;
            }
            if (wildcard.isUnbounded()) {
                continue;
            }
            // Use the source capture, including substituted declaration bounds.
            // A lower bound must be writable, an upper bound must be readable.
            SType argument = context.argument(parameters[i]);
            boolean compatible = wildcard.lowerBound() == null ?
                    argument.isInstanceOf(wildcard.upperBound().toType()) :
                    wildcard.lowerBound().toType().isInstanceOf(argument);
            if (!compatible) {
                return false;
            }
        }
        return true;
    }

    // A Java class name and its script view (e.g. Integer and boxed int)
    // expose different members, but represent the same invariant type argument.
    private static boolean sameArgument(TypeSignature expected, TypeSignature actual) {
        if (expected.equals(actual)) {
            return true;
        }
        if (expected instanceof TypeSignature.Concrete a && actual instanceof TypeSignature.Concrete b) {
            // A captured wildcard also has a JVM class, but only its upper bound is known.
            return !(a.type() instanceof JavaTypeContext.CapturedType || b.type() instanceof JavaTypeContext.CapturedType) &&
                    !(a.type() instanceof SIntersectionType || b.type() instanceof SIntersectionType) &&
                    a.type().hasSameErasure(b.type());
        }
        if (expected instanceof TypeSignature.Array a && actual instanceof TypeSignature.Array b) {
            return sameArgument(a.component(), b.component());
        }
        if (expected instanceof Parameterized a && actual instanceof Parameterized b &&
                a.rawType() == b.rawType() && Objects.equals(a.owner(), b.owner())) {
            for (int i = 0; i < a.arguments().size(); i++) {
                if (!sameArgument(a.arguments().get(i), b.arguments().get(i))) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    // Each edge applies the current arguments before looking at the next declaration.
    SClassType asSupertype(Class<?> target) {
        if (clazz == target) {
            return this;
        }
        Class<?>[] interfaces = clazz.getInterfaces();
        for (int i = 0; i < interfaces.length; i++) {
            if (target.isAssignableFrom(interfaces[i])) {
                return context.parent(interfaces[i], clazz.getGenericInterfaces()[i]).asSupertype(target);
            }
        }
        return context.parent(clazz.getSuperclass(), clazz.getGenericSuperclass()).asSupertype(target);
    }

    @Override
    public @Nullable SType getBaseType() {
        if (clazz.isInterface()) {
            return null;
        } else {
            return context.resolve(clazz.getGenericSuperclass());
        }
    }

    @Override
    public List<ConstructorReference> getConstructors() {
        return Arrays.stream(clazz.getDeclaredConstructors())
                .filter(c -> !c.isSynthetic())
                .map(c -> new NativeConstructorReference(c, this))
                .map(c -> (ConstructorReference) c)
                .toList();
    }

    @Override
    public List<PropertyReference> getDeclaredProperties() {
        return Arrays.stream(clazz.getDeclaredFields())
                .filter(f -> !f.isSynthetic())
                .map(f -> new FieldPropertyReference(f, context))
                .map(f -> (PropertyReference) f)
                .toList();
    }

    @Override
    public List<MethodReference> getDeclaredMethods() {
        return Arrays.stream(this.clazz.getDeclaredMethods())
                .filter(m -> !m.isSynthetic())
                .filter(m -> !m.isBridge())
                .filter(m -> !Modifier.isStatic(m.getModifiers()) ||
                        (!m.isAnnotationPresent(Getter.class) && !m.isAnnotationPresent(Setter.class)))
                .map(m -> new NativeMethodReference(m, this))
                .map(r -> (MethodReference) r)
                .toList();
    }

    @Override
    public List<SType> getInterfaces() {
        return Arrays.stream(clazz.getGenericInterfaces())
                .map(context::resolve)
                .toList();
    }

    // A lambda targeting Consumer<? super T> can take T. Invoking an existing
    // Consumer<? extends T> instead requires its actual captured parameter.
    public @Nullable SFunction getInvocationType() {
        if (signature != null && InterfaceHelper.isFuncInterface(clazz)) {
            return SFunctionalInterface.from(capture(), false);
        }
        return getCallableType();
    }

    @Override
    public @Nullable SFunction getCallableType() {
        if (callableType != null) {
            return callableType;
        }
        if (InterfaceHelper.isFuncInterface(clazz)) {
            return SFunctionalInterface.from(this);
        } else {
            return null;
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof SClassType other) {
            return other.clazz == clazz && Objects.equals(signature, other.signature);
        } else {
            return false;
        }
    }

    @Override
    public int hashCode() {
        return signature == null ? clazz.hashCode() : signature.hashCode();
    }

    @Override
    public String toString() {
        return signature == null ? displayName(clazz) : signature.toString();
    }

    static String displayName(Class<?> clazz) {
        return clazz.isAnnotationPresent(ScriptApi.class) ? clazz.getSimpleName() : "Java::" + clazz.getName();
    }
}