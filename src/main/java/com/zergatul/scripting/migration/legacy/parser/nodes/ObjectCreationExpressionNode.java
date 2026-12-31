package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class ObjectCreationExpressionNode extends ExpressionNode {

    public final Token keyword;
    public final TypeNode typeNode;
    public final ArgumentsListNode arguments;

    public ObjectCreationExpressionNode(Token keyword, TypeNode typeNode, ArgumentsListNode arguments) {
        super(ParserNodeType.OBJECT_CREATION_EXPRESSION, TextRange.combine(keyword, arguments));
        this.keyword = keyword;
        this.typeNode = typeNode;
        this.arguments = arguments;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, typeNode, arguments);
    }
}