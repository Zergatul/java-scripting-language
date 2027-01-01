package com.zergatul.scripting.completion;

import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.binding.nodes.*;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.symbols.ClassSymbol;
import com.zergatul.scripting.type.*;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class TypesCompletionProvider<T> extends AbstractCompletionProvider<T> {

    private static final SType[] PREDEFINED_TYPES = new SType[] {
            SBoolean.instance,
            SInt8.instance,
            SInt16.instance,
            SInt.instance,
            SInt64.instance,
            SChar.instance,
            SFloat32.instance,
            SFloat.instance,
            SString.instance
    };

    private final @Nullable JavaInteropSuggestionProvider provider;

    public TypesCompletionProvider(SuggestionFactory<T> factory) {
        this(factory, null);
    }

    public TypesCompletionProvider(SuggestionFactory<T> factory, @Nullable JavaInteropSuggestionProvider provider) {
        super(factory);
        this.provider = provider;
    }

    @Override
    public List<T> provide(CompilationParameters parameters, BinderOutput output, CompletionContext context) {
        boolean baseType = context.isBaseType();
        if (!baseType && !context.canExpression() && !context.canType()) {
            return List.of();
        }

        List<T> suggestions = new ArrayList<>();
        boolean javaAllowed = parameters.getInteropPolicy() == null || parameters.getInteropPolicy().isJavaTypeUsageAllowed();
        if (javaAllowed) {
            suggestions.add(factory.getJavaTypeSuggestion(new ClassSuggestion("Java::", ClassSuggestionType.PACKAGE)));
        }
        if (!baseType) {
            for (SType type : PREDEFINED_TYPES) {
                suggestions.addAll(factory.getTypeSuggestion(type));
            }
        }

        Set<String> excluded = new HashSet<>();
        Set<String> imports = new LinkedHashSet<>();
        Set<String> packages = new LinkedHashSet<>();
        for (BoundCompilationUnitMemberNode member : output.unit().members.members) {
            if (member instanceof BoundClassNode clazz && !clazz.name.value.isEmpty()) {
                excluded.add(clazz.name.value);
                if (!baseType) {
                    suggestions.add(factory.getClassSuggestion((ClassSymbol) clazz.name.getSymbol()));
                }
            } else if (member instanceof BoundTypeAliasNode alias && !alias.name.token.value.isEmpty()) {
                excluded.add(alias.name.token.value);
                if (!baseType) {
                    suggestions.add(factory.getTypeAliasSuggestion(alias.getAliasType()));
                }
            } else if (member instanceof BoundImportNode imported) {
                if (imported.importedType != null) {
                    imports.add(imported.syntaxNode.simpleName());
                } else if (imported.syntaxNode.wildcard != null) {
                    packages.add(imported.syntaxNode.name.value);
                }
            }
        }

        imports.removeAll(excluded);
        for (Class<?> clazz : parameters.getCustomTypes()) {
            String name = clazz.getAnnotation(CustomType.class).name();
            if (excluded.add(name) && !baseType && !imports.contains(name)) {
                suggestions.add(factory.getCustomTypeSuggestion(clazz));
            }
        }

        if (javaAllowed && provider != null && !packages.isEmpty()) {
            // A name in two wildcard packages requires an explicit import to be usable.
            Set<String> candidates = new LinkedHashSet<>();
            for (String prefix : packages) {
                for (ClassSuggestion candidate : provider.suggest(prefix)) {
                    if (candidate.type() == ClassSuggestionType.CLASS && !candidates.add(candidate.value())) {
                        excluded.add(candidate.value());
                    }
                }
            }
            candidates.removeAll(excluded);
            imports.addAll(candidates);
        }
        for (String name : imports) {
            suggestions.add(factory.getJavaTypeSuggestion(new ClassSuggestion(name, ClassSuggestionType.CLASS)));
        }
        return suggestions;
    }
}