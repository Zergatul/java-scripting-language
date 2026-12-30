package com.zergatul.scripting.type;

import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.type.TypeSignature.*;
import org.objectweb.asm.MethodVisitor;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static org.objectweb.asm.Opcodes.CHECKCAST;

/** Resolves reflected declarations in the context of their declaring Java type. */
final class JavaTypeContext {

    static final JavaTypeContext EMPTY = new JavaTypeContext(Map.of());

    private final Map<TypeVariable<?>, TypeSignature> bindings;

    private JavaTypeContext(Map<TypeVariable<?>, TypeSignature> bindings) {
        this.bindings = bindings;
    }

    static JavaTypeContext of(Parameterized signature) {
        Map<TypeVariable<?>, TypeSignature> bindings = new HashMap<>(signature.bindings());
        bindings.replaceAll((variable, argument) -> argument instanceof Wildcard wildcard ?
                TypeSignature.of(new CapturedType(variable, wildcard)) : argument);
        return new JavaTypeContext(bindings);
    }

    // Walk the Java hierarchy even when the script normally projects the parent
    // to a built-in type such as Future or a registered custom type.
    SClassType parent(Class<?> raw, Type generic) {
        if (generic instanceof ParameterizedType) {
            TypeSignature signature = TypeSignature.fromJava(generic).substitute(bindings);
            if (signature.isClosed()) {
                return (SClassType) signature.toType();
            }
        }
        return SClassType.create(raw);
    }

    SType resolve(Type type) {
        if (type instanceof Class<?> clazz) {
            return SType.fromJavaType(clazz);
        }
        TypeSignature signature = TypeSignature.fromJava(type);
        return project(bindings.isEmpty() ? signature : signature.substitute(bindings));
    }

    // Reading a captured value exposes its upper bound. Writes and method
    // arguments must still be checked against the original capture.
    SType read(Type type, Class<?> erased) {
        return read(resolve(type), erased);
    }

    static SType read(SType type, Class<?> erased) {
        SType result = type instanceof CapturedType captured ? captured.upper : type;
        // A CHECKCAST to a non-public class from generated code would fail
        // even for a public member such as List<PackagePrivate>.get().
        SType component = result;
        while (component instanceof SArrayType array) {
            component = array.getElementsType();
        }
        if (!erased.isPrimitive() && result != SVoidType.instance &&
                !(component instanceof SDeclaredType || component instanceof SGenericFunction)) {
            Class<?> clazz = component.getJavaClass();
            if (result.getJavaClass() != erased && (!Modifier.isPublic(clazz.getModifiers()) ||
                    clazz.getModule().isNamed() && !clazz.getModule().isExported(clazz.getPackageName()))) {
                return SType.fromJavaType(erased);
            }
        }
        return result;
    }

    static SType project(TypeSignature signature) {
        // Unbound parameters of raw classes and generic methods retain their
        // erased types until method type arguments can be supplied or inferred.
        return switch (signature) {
            case Variable variable -> SType.fromJavaType(SType.eraseTypeVariableBound(variable.parameter()));
            case Wildcard wildcard -> project(wildcard.upperBound());
            case TypeSignature.Array array -> new SArrayType(project(array.component()));
            case Parameterized type when type.rawType() == CompletableFuture.class -> {
                SType result = read(project(type.arguments().getFirst()), Object.class);
                yield new SFuture(type, result instanceof SClassType clazz && clazz.getJavaClass() == Void.class ?
                        SVoidType.instance : result);
            }
            case Parameterized type when !type.isClosed() -> {
                // Keep known arguments when only part of a signature is open.
                Parameterized bounded = (Parameterized) type.substitute(v ->
                        TypeSignature.fromJava(SType.eraseTypeVariableBound(v.parameter())));
                if (type.arguments().stream().anyMatch(TypeSignature::isClosed)) {
                    yield project(bounded);
                }
                // Resolve callable members on demand. A generic SAM may return
                // another instantiation of itself with a fresh method variable.
                yield InterfaceHelper.isFuncInterface(type.rawType()) ?
                        new SClassType(bounded, true) : SClassType.create(type.rawType());
            }
            case Parameterized type when type.rawType().isAnnotationPresent(CustomType.class) ->
                    new SCustomType(new SClassType(type));
            default -> signature.toType();
        };
    }

    List<MethodParameter> parameters(Executable executable) {
        // Parameter.getParameterizedType accounts for implicit constructor parameters.
        return Arrays.stream(executable.getParameters())
                .map(p -> new MethodParameter(p.getName(), resolve(p.getParameterizedType())))
                .toList();
    }

    static void castResult(MethodVisitor visitor, Class<?> erased, SType result) {
        if (!erased.isPrimitive() && result != SVoidType.instance && !erased.descriptorString().equals(result.getDescriptor())) {
            visitor.visitTypeInsn(CHECKCAST, result.getInternalName());
        }
    }

    // A wildcard member must not accept arbitrary writes through its upper bound.
    // Use a distinct capture per receiver. Full wildcard containment is separate.
    static final class CapturedType extends SReferenceType {
        private final SType upper;
        private final SType lower;

        CapturedType(TypeVariable<?> parameter, Wildcard wildcard) {
            SType bound = project(wildcard.upperBound());
            SType declared = SType.fromJavaType(SType.eraseTypeVariableBound(parameter));
            upper = bound.isInstanceOf(declared) ? bound : declared;
            lower = wildcard.lowerBound() == null ? null : project(wildcard.lowerBound());
        }

        SType lambdaType() {
            return lower != null ? lower : upper;
        }

        @Override
        public Class<?> getJavaClass() {
            return upper.getJavaClass();
        }

        @Override
        public SType getBaseType() {
            return upper;
        }

        @Override
        public boolean isAssignableFrom(SType other) {
            return this == other || lower != null && other.isInstanceOf(lower);
        }

        @Override
        public boolean isInstanceOf(SType other) {
            return this == other || upper.isInstanceOf(other);
        }

        @Override
        public String toString() {
            return upper.toString();
        }
    }
}