package com.zergatul.scripting.tests.completion.suggestions;

import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.binding.nodes.BoundDeclarationPatternNode;
import com.zergatul.scripting.binding.nodes.BoundForEachLoopStatementNode;
import com.zergatul.scripting.binding.nodes.BoundParameterNode;
import com.zergatul.scripting.binding.nodes.BoundTryStatementNode;
import com.zergatul.scripting.binding.nodes.BoundVariableDeclarationNode;
import com.zergatul.scripting.symbols.LiftedVariable;
import com.zergatul.scripting.symbols.LocalVariable;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import org.junit.jupiter.api.Assertions;

public class LocalVariableSuggestion extends Suggestion {

    private final LocalVariable variable;

    public LocalVariableSuggestion(TestCompletionContext context, String name) {
        this(extract(context.output(), name));
    }

    public LocalVariableSuggestion(LocalVariable variable) {
        this.variable = variable;
    }

    public static LocalVariableSuggestion getParameter(TestCompletionContext context, String name) {
        ParameterVisitor visitor = new ParameterVisitor(name);
        context.output().unit().accept(visitor);
        Assertions.assertNotNull(visitor.result);
        return new LocalVariableSuggestion(visitor.result);
    }

    private static LocalVariable extract(BinderOutput output, String name) {
        LocalVariableVisitor visitor = new LocalVariableVisitor(name);
        output.unit().accept(visitor);
        Assertions.assertNotNull(visitor.result);
        return visitor.result;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof LocalVariableSuggestion other) {
            return other.variable == variable;
        } else {
            return false;
        }
    }

    @Override
    public String toString() {
        return String.format("LocalVar[%s %s]", variable.getType(), variable.getName());
    }

    private static class LocalVariableVisitor extends BinderTreeVisitor {

        public LocalVariable result;
        private final String name;

        public LocalVariableVisitor(String name) {
            this.name = name;
        }

        @Override
        public void visit(BoundVariableDeclarationNode node) {
            if (result == null && node.name.value.equals(name)) {
                if (node.name.getSymbol() instanceof LiftedVariable lifted) {
                    result = lifted.getUnderlying();
                } else {
                    result = (LocalVariable) node.name.getSymbol();
                }
            }
        }

        @Override
        public void visit(BoundForEachLoopStatementNode node) {
            if (result == null && node.name.value.equals(name)) {
                result = (LocalVariable) node.name.getSymbol();
            }
        }

        @Override
        public void visit(BoundTryStatementNode node) {
            if (result == null && node.exceptionSymbol != null && node.exceptionSymbol.token.value.equals(name)) {
                result = node.exceptionSymbol.symbolRef.asLocalVariableExpanded();
            }
        }

        @Override
        public void visit(BoundDeclarationPatternNode node) {
            if (result == null && node.symbolNode.symbolRef.get().getName().equals(name)) {
                result = node.symbolNode.symbolRef.asLocalVariableExpanded();
            }
        }
    }

    private static class ParameterVisitor extends BinderTreeVisitor {

        public LocalVariable result;
        private final String name;

        public ParameterVisitor(String name) {
            this.name = name;
        }

        @Override
        public void visit(BoundParameterNode node) {
            if (result == null && node.getName().value.equals(name)) {
                result = node.getName().symbolRef.asLocalVariableExpanded();
            }
        }
    }
}