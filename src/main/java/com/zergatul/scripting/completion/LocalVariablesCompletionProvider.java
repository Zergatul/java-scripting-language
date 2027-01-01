package com.zergatul.scripting.completion;

import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.binding.nodes.*;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.symbols.LiftedVariable;
import com.zergatul.scripting.symbols.LocalVariable;
import com.zergatul.scripting.symbols.SymbolRef;

import java.util.ArrayList;
import java.util.List;

public class LocalVariablesCompletionProvider<T> extends AbstractCompletionProvider<T> {

    public LocalVariablesCompletionProvider(SuggestionFactory<T> factory) {
        super(factory);
    }

    @Override
    public List<T> provide(CompilationParameters parameters, BinderOutput output, CompletionContext context) {
        if (!context.canExpression()) {
            return List.of();
        }

        context = context.closestStatement(output);
        if (context == null) {
            return List.of();
        }

        List<T> suggestions = new ArrayList<>();
        BoundNode child = null;
        for (SearchEntry current = context.entry; current != null; current = current.parent) {
            switch (current.node) {
                case BoundBlockStatementNode block ->
                        addPriorLocals(suggestions, block.statements, child, context);
                case BoundStatementsListNode list ->
                        addPriorLocals(suggestions, list.statements, child, context);
                case BoundForLoopStatementNode loop -> {
                    if (loop.init instanceof BoundVariableDeclarationNode declaration &&
                            !loop.syntaxNode.semicolon1.isMissing() &&
                            loop.syntaxNode.semicolon1.getRange().isBefore(context.line, context.column)) {
                        addLocal(suggestions, declaration.name.symbolRef);
                    }
                }
                case BoundTryStatementNode statement -> {
                    if (statement.exceptionSymbol != null && statement.catchBlock == child) {
                        addLocal(suggestions, statement.exceptionSymbol.symbolRef);
                    }
                }
                default -> {}
            }
            child = current.node;
        }
        return suggestions;
    }

    private void addPriorLocals(List<T> suggestions, List<BoundStatementNode> statements, BoundNode child, CompletionContext context) {
        for (BoundStatementNode statement : statements) {
            // A recovered declaration can end exactly at the cursor inside its own initializer.
            if (statement == child || statement.getRange().getEnd().isAfter(context.line, context.column)) {
                break;
            }
            if (statement instanceof BoundVariableDeclarationNode declaration) {
                addLocal(suggestions, declaration.name.symbolRef);
            }
            if (statement instanceof BoundIfStatementNode condition) {
                for (SymbolRef ref : condition.flow.fallthroughLocals()) {
                    addLocal(suggestions, ref);
                }
            }
        }
    }

    private void addLocal(List<T> suggestions, SymbolRef ref) {
        if (ref.get() instanceof LocalVariable || ref.get() instanceof LiftedVariable) {
            LocalVariable local = ref.asLocalVariableExpanded();
            if (local.getName() != null && !local.getName().isEmpty()) {
                suggestions.add(factory.getLocalVariableSuggestion(local));
            }
        }
    }
}