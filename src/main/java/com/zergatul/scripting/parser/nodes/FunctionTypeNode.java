package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class FunctionTypeNode extends TypeNode {

    public final @Nullable Token openParen;
    public final SeparatedList<FunctionTypeParameterNode> parameters;
    public final @Nullable Token closeParen;
    public final Token arrow;
    public final TypeNode returnTypeNode;

    public FunctionTypeNode(
            @Nullable Token openParen,
            SeparatedList<FunctionTypeParameterNode> parameters,
            @Nullable Token closeParen,
            Token arrow,
            TypeNode returnTypeNode
    ) {
        super(ParserNodeType.FUNCTION_TYPE, TextRange.combine(openParen != null ? openParen : parameters.getNodeAt(0), returnTypeNode));
        this.openParen = openParen;
        this.parameters = parameters;
        this.closeParen = closeParen;
        this.arrow = arrow;
        this.returnTypeNode = returnTypeNode;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        parameters.getNodes().forEach(p -> p.accept(visitor));
        returnTypeNode.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        if (openParen != null) {
            nodes.add(openParen);
        }
        nodes.addAll(parameters.getChildNodes());
        if (closeParen != null) {
            nodes.add(closeParen);
        }
        nodes.add(arrow);
        nodes.add(returnTypeNode);
        return nodes;
    }
}