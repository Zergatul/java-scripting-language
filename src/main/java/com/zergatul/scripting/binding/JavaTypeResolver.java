package com.zergatul.scripting.binding;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.binding.nodes.BoundCustomTypeNode;
import com.zergatul.scripting.binding.nodes.BoundImportNode;
import com.zergatul.scripting.binding.nodes.BoundTypeArgumentListNode;
import com.zergatul.scripting.binding.nodes.BoundTypeNode;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.compiler.CompilerContext;
import com.zergatul.scripting.parser.nodes.CustomTypeNode;
import com.zergatul.scripting.parser.nodes.ImportNode;
import com.zergatul.scripting.parser.nodes.JavaTypeNode;
import com.zergatul.scripting.parser.nodes.NameExpressionNode;
import com.zergatul.scripting.parser.nodes.ParameterizedTypeNode;
import com.zergatul.scripting.type.*;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Function;

class JavaTypeResolver {

    private record BoundCheck(BoundTypeNode argument, SType actual, SType bound, String parameter) {}

    private final List<BoundCheck> checks = new ArrayList<>();
    private final CompilerContext context;
    private final List<DiagnosticMessage> diagnostics;
    private final Map<String, Class<?>> customTypes;
    private final Map<String, BoundImportNode> explicit;
    private final Map<String, ImportNode> packages;
    private final Map<String, Optional<SClassType>> cache;

    JavaTypeResolver(CompilerContext context, CompilationParameters parameters, List<DiagnosticMessage> diagnostics) {
        this.context = context;
        this.diagnostics = diagnostics;
        this.customTypes = new HashMap<>();
        this.explicit = new HashMap<>();
        this.packages = new LinkedHashMap<>();
        this.cache = new HashMap<>();
        for (Class<?> clazz : parameters.getCustomTypes()) {
            customTypes.putIfAbsent(clazz.getAnnotation(CustomType.class).name(), clazz);
        }
    }

    // A trial binding shares the compilation's imports and class cache, but
    // owns its diagnostics and deferred type argument checks.
    JavaTypeResolver(JavaTypeResolver source, List<DiagnosticMessage> diagnostics) {
        this.context = source.context;
        this.diagnostics = diagnostics;
        this.customTypes = source.customTypes;
        this.explicit = source.explicit;
        this.packages = source.packages;
        this.cache = source.cache;
    }

    BoundImportNode bindImport(ImportNode node, DeclarationTable declarations) {
        if (node.name.tokens.getLast().isMissing()) {
            return new BoundImportNode(node, null);
        }
        if (!context.isJavaTypeUsageAllowed()) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.JavaTypeNotAllowed, node, context.getJavaTypeUsageError()));
            return new BoundImportNode(node, null);
        }

        String qualified = node.name.value;
        if (node.wildcard != null) {
            packages.putIfAbsent(qualified, node);
            return new BoundImportNode(node, null);
        }

        SClassType type = load(qualified);
        if (type == null) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.JavaTypeDoesNotExist, node.name, qualified));
        }
        BoundImportNode bound = new BoundImportNode(node, type);
        String name = node.simpleName();
        BoundImportNode previous = explicit.putIfAbsent(name, bound);
        if (declarations.hasSymbol(name) || (previous != null && !previous.syntaxNode.name.value.equals(qualified))) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.SymbolAlreadyDeclared, node.name, name));
        }
        return bound;
    }

    @Nullable Class<?> genericClass(BoundTypeNode base) {
        if (base.type == SUnknown.instance) {
            return null;
        }
        SType host = base.type instanceof SCustomType custom ? custom.javaType() : base.type;
        if (!(host instanceof SClassType raw) || raw.getSignature() != null || raw.getJavaClass().getTypeParameters().length == 0) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.NotGenericType, base, base.type));
            return null;
        }
        Class<?> clazz = raw.getJavaClass();
        if (TypeSignature.Parameterized.requiresOwner(clazz)) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.GenericOwnerRequired, base, base.type));
            return null;
        }
        return clazz;
    }

    SType parameterize(ParameterizedTypeNode node, BoundTypeNode base, List<BoundTypeNode> arguments) {
        if (base.type == SUnknown.instance || node.close.isMissing() ||
                arguments.stream().anyMatch(argument -> elementType(argument.type) == SUnknown.instance)) {
            return SUnknown.instance;
        }

        Class<?> clazz = genericClass(base);
        if (clazz == null) {
            return SUnknown.instance;
        }
        var parameters = clazz.getTypeParameters();
        if (parameters.length != arguments.size()) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.GenericArityMismatch, node, base.type, parameters.length, arguments.size()));
            return SUnknown.instance;
        }

        var signature = new TypeSignature.Parameterized(clazz, null,
                arguments.stream().map(argument -> TypeSignature.of(argument.type)).toList());
        for (int i = 0; i < parameters.length; i++) {
            for (var bound : parameters[i].getBounds()) {
                if (bound == Object.class) {
                    continue;
                }
                SType expected = TypeSignature.fromJava(bound).substitute(signature.bindings()).toType();
                checks.add(new BoundCheck(arguments.get(i), signature.arguments().get(i).toType(), expected, parameters[i].getName()));
            }
        }
        SClassType result = (SClassType) signature.toType();
        return base.type instanceof SCustomType ? new SCustomType(result) : result;
    }

    List<MethodReference> infer(
            List<MethodReference> methods, int argumentCount, NameExpressionNode name,
            Function<NativeMethodReference, NativeMethodReference.Specialization> specialize
    ) {
        if (methods.stream().noneMatch(m -> m instanceof NativeMethodReference java &&
                java.getUnderlying().getParameterCount() == argumentCount && java.getUnderlying().getTypeParameters().length > 0)) {
            return methods;
        }

        List<MethodReference> candidates = new ArrayList<>();
        JavaInvocable.BoundViolation violation = null;
        for (MethodReference method : methods) {
            if (method.getParameters().size() != argumentCount) {
                continue;
            }
            if (method instanceof NativeMethodReference java && java.getUnderlying().getTypeParameters().length > 0) {
                var candidate = specialize.apply(java);
                if (candidate.violation() != null) {
                    violation = candidate.violation();
                    continue;
                }
                method = candidate.method();
            }
            candidates.add(method);
        }
        if (candidates.isEmpty() && violation != null) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.InvalidTypeArgumentBound, name,
                    violation.argument(), violation.bound(), violation.parameter()));
        }
        return candidates;
    }

    List<MethodReference> specialize(String name, List<MethodReference> methods, BoundTypeArgumentListNode arguments) {
        List<SType> types = arguments.arguments.stream().map(argument -> argument.type).toList();
        if (types.stream().anyMatch(type -> elementType(type) == SUnknown.instance)) {
            return List.of();
        }

        boolean generic = false;
        JavaInvocable.BoundViolation violation = null;
        List<MethodReference> candidates = new ArrayList<>();
        for (MethodReference method : methods) {
            if (!(method instanceof NativeMethodReference java)) {
                continue;
            }
            int arity = java.getUnderlying().getTypeParameters().length;
            if (arity == 0) {
                continue;
            }
            generic = true;
            if (arity != types.size()) {
                continue;
            }

            var candidate = java.specialize(types);
            if (candidate.violation() == null) {
                candidates.add(candidate.method());
            } else if (violation == null) {
                violation = candidate.violation();
            }
        }

        // A failed bound eliminates one overload. Report it only if every
        // candidate of the requested generic arity failed.
        if (candidates.isEmpty()) {
            if (violation != null) {
                diagnostics.add(new DiagnosticMessage(BinderErrors.InvalidTypeArgumentBound, arguments.arguments.get(violation.index()),
                        violation.argument(), violation.bound(), violation.parameter()));
            } else if (generic) {
                diagnostics.add(new DiagnosticMessage(BinderErrors.GenericMethodArityMismatch, arguments, name, types.size()));
            } else {
                diagnostics.add(new DiagnosticMessage(BinderErrors.TypeArgumentsNotAllowed, arguments));
            }
        }
        return candidates;
    }

    // Aliases and base types can mention script classes before their inheritance is known.
    void validateBounds() {
        for (BoundCheck check : checks) {
            if (!check.actual.isInstanceOf(check.bound)) {
                diagnostics.add(new DiagnosticMessage(BinderErrors.InvalidTypeArgumentBound,
                        check.argument, check.actual, check.bound, check.parameter));
            }
        }
    }

    static SType elementType(SType type) {
        while (type instanceof SArrayType array) {
            type = array.getElementsType();
        }
        return type;
    }

    SType resolve(JavaTypeNode node) {
        if (!context.isJavaTypeUsageAllowed()) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.JavaTypeNotAllowed, node, context.getJavaTypeUsageError()));
            return SUnknown.instance;
        }
        SClassType type = load(node.name.value);
        if (type == null) {
            diagnostics.add(new DiagnosticMessage(BinderErrors.JavaTypeDoesNotExist, node, node.name.value));
            return SUnknown.instance;
        }
        return type;
    }

    @Nullable BoundCustomTypeNode resolve(CustomTypeNode node) {
        String name = node.value;
        BoundImportNode imported = explicit.get(name);
        if (imported != null) {
            SType type = imported.importedType == null ? SUnknown.instance : imported.importedType;
            return new BoundCustomTypeNode(node, type, imported.syntaxNode);
        }
        Class<?> custom = customTypes.get(name);
        if (custom != null) {
            return new BoundCustomTypeNode(node, SType.fromJavaType(custom));
        }

        BoundCustomTypeNode match = null;
        for (ImportNode wildcard : packages.values()) {
            SClassType type = load(wildcard.name.value + "." + name);
            if (type != null) {
                if (match != null) {
                    diagnostics.add(new DiagnosticMessage(BinderErrors.AmbiguousImport, node, name, match.type, type));
                    return new BoundCustomTypeNode(node, SUnknown.instance);
                }
                match = new BoundCustomTypeNode(node, type, wildcard);
            }
        }
        return match;
    }

    // One cache per compilation, including failed lookups. Never initialize a class just to resolve its name.
    private @Nullable SClassType load(String name) {
        return cache.computeIfAbsent(name, key -> {
            try {
                // TODO: Preserve Java members while sharing SBoxedType's arithmetic and
                // unboxing. For explicit Integer, x + 1 works but x + x and let n: int = x fail.
                return Optional.of(SClassType.create(Class.forName(key, false, context.getJavaTypeClassLoader())));
            } catch (ClassNotFoundException e) {
                return Optional.empty();
            }
        }).orElse(null);
    }
}