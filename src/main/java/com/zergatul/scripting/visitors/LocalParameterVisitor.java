package com.zergatul.scripting.visitors;

import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.binding.nodes.BoundLambdaExpressionNode;
import com.zergatul.scripting.binding.nodes.BoundNameExpressionNode;
import com.zergatul.scripting.binding.nodes.BoundThisExpressionNode;
import com.zergatul.scripting.symbols.*;
import com.zergatul.scripting.type.SType;

import java.util.ArrayList;
import java.util.List;

public class LocalParameterVisitor extends BinderTreeVisitor {

    private final List<LiftedVariable> parameters = new ArrayList<>();

    public List<LiftedVariable> getParameters() {
        return parameters;
    }

    public boolean hasThisLocalVariable() {
        return !parameters.isEmpty() && parameters.getFirst().getUnderlying() instanceof ThisLocalVariable;
    }

    public void ensureThisLocalVariable(SType type) {
        if (!hasThisLocalVariable()) {
            parameters.addFirst(new LiftedVariable(new ThisLocalVariable(type)));
        }
    }

    @Override
    public void explicitVisit(BoundLambdaExpressionNode node) {
        // Only the captures belong to the enclosing method. Visiting the body would
        // also collect the lambda's own parameters captured by nested lambdas.
        for (CapturedVariable captured : node.captured) {
            collectParameter(captured);
        }
    }

    @Override
    public void visit(BoundNameExpressionNode node) {
        if (node.getSymbol() instanceof Variable variable) {
            collectParameter(variable);
        }
    }

    private void collectParameter(Variable variable) {
        while (variable instanceof CapturedVariable captured) {
            variable = captured.getUnderlying();
        }
        if (variable instanceof LiftedVariable lifted &&
                lifted.getUnderlying() instanceof LocalParameter &&
                !parameters.contains(lifted)) {
            parameters.add(lifted);
        }
    }

    @Override
    public void explicitVisit(BoundThisExpressionNode node) {
        ensureThisLocalVariable(node.type);
    }
}