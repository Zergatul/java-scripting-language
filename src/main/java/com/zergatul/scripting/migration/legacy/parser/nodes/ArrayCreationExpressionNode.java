package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class ArrayCreationExpressionNode extends ExpressionNode {

    public final Token keyword;
    public final TypeNode typeNode;
    public final Token openBracket;
    public final ExpressionNode lengthExpression;
    public final Token closeBracket;

    public ArrayCreationExpressionNode(
            Token keyword,
            TypeNode typeNode,
            Token openBracket,
            ExpressionNode lengthExpression,
            Token closeBracket
    ) {
        super(ParserNodeType.ARRAY_CREATION_EXPRESSION, TextRange.combine(keyword, closeBracket));
        this.keyword = keyword;
        this.typeNode = typeNode;
        this.openBracket = openBracket;
        this.lengthExpression = lengthExpression;
        this.closeBracket = closeBracket;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, typeNode, openBracket, lengthExpression, closeBracket);
    }
}