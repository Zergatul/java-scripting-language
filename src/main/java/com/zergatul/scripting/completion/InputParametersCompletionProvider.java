package com.zergatul.scripting.completion;

import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.type.SFunctionalInterface;

import java.util.List;

public class InputParametersCompletionProvider<T> extends AbstractCompletionProvider<T> {

    public InputParametersCompletionProvider(SuggestionFactory<T> factory) {
        super(factory);
    }

    @Override
    public List<T> provide(CompilationParameters parameters, BinderOutput output, CompletionContext context) {
        if (!context.canExpression()) {
            return List.of();
        }

        var method = parameters.getEntryPoint();
        if (method.getParameters().isEmpty()) {
            return List.of();
        }

        if (context.type == ContextType.NO_CODE || context.type == ContextType.AFTER_LAST_WITH_STATEMENTS || context.type == ContextType.AFTER_LAST_NO_STATEMENTS) {
            return getSuggestions(method);
        }

        for (CompletionContext current = context; current != null; current = current.up()) {
            if (current.entry == null) {
                break;
            }

            switch (current.entry.node.getNodeType()) {
                case COMPILATION_UNIT_MEMBERS -> {
                    return List.of();
                }
                case STATEMENTS_LIST -> {
                    return getSuggestions(method);
                }
            }
        }

        return List.of();
    }

    private List<T> getSuggestions(SFunctionalInterface method) {
        return method.getParameters().stream()
                .map(p -> factory.getInputParameterSuggestion(p.name(), p.type()))
                .toList();
    }
}