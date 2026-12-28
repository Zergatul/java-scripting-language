package com.zergatul.scripting.completion;

import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.binding.nodes.*;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.symbols.ClassSymbol;

import java.util.ArrayList;
import java.util.List;

public class BaseClassCompletionProvider<T> extends AbstractCompletionProvider<T> {

    public BaseClassCompletionProvider(SuggestionFactory<T> factory) {
        super(factory);
    }

    @Override
    public List<T> provide(CompilationParameters parameters, BinderOutput output, CompletionContext context) {
        if (context.isBaseType()) {
            BoundNode current = context.entry.node instanceof BoundTypeNode ? context.entry.parent.node : context.entry.node;
            List<T> suggestions = new ArrayList<>();
            for (BoundCompilationUnitMemberNode member : output.unit().members.members) {
                if (member instanceof BoundTypeAliasNode alias) {
                    suggestions.add(factory.getTypeAliasSuggestion(alias.getAliasType()));
                }
                if (member instanceof BoundClassNode clazz && clazz != current && !clazz.name.value.isEmpty()) {
                    suggestions.add(factory.getClassSuggestion((ClassSymbol) clazz.name.getSymbol()));
                }
            }
            return suggestions;
        }
        return List.of();
    }
}