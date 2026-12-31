package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class TypeCastExpressionNode extends ExpressionNode {

    public final ExpressionNode expression;
    public final Token keyword;
    public final TypeNode type;

    public TypeCastExpressionNode(ExpressionNode expression, Token keyword, TypeNode type) {
        super(ParserNodeType.TYPE_CAST_EXPRESSION, TextRange.combine(expression, type));
        this.expression = expression;
        this.keyword = keyword;
        this.type = type;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(expression, keyword, type);
    }
}