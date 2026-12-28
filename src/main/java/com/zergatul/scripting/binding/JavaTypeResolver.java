package com.zergatul.scripting.binding;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.binding.nodes.BoundCustomTypeNode;
import com.zergatul.scripting.binding.nodes.BoundImportNode;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.compiler.CompilerContext;
import com.zergatul.scripting.parser.nodes.CustomTypeNode;
import com.zergatul.scripting.parser.nodes.ImportNode;
import com.zergatul.scripting.parser.nodes.JavaTypeNode;
import com.zergatul.scripting.type.*;
import org.jspecify.annotations.Nullable;

import java.util.*;

class JavaTypeResolver {

    private final CompilerContext context;
    private final List<DiagnosticMessage> diagnostics;
    private final Map<String, Class<?>> customTypes = new HashMap<>();
    private final Map<String, BoundImportNode> explicit = new HashMap<>();
    private final Map<String, ImportNode> packages = new LinkedHashMap<>();
    private final Map<String, Optional<SClassType>> cache = new HashMap<>();

    JavaTypeResolver(CompilerContext context, CompilationParameters parameters, List<DiagnosticMessage> diagnostics) {
        this.context = context;
        this.diagnostics = diagnostics;
        for (Class<?> clazz : parameters.getCustomTypes()) {
            customTypes.putIfAbsent(clazz.getAnnotation(CustomType.class).name(), clazz);
        }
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
                return Optional.of(SClassType.create(Class.forName(key, false, context.getJavaTypeClassLoader())));
            } catch (ClassNotFoundException e) {
                return Optional.empty();
            }
        }).orElse(null);
    }
}