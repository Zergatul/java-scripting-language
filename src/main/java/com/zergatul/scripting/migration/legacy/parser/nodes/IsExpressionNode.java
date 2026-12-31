package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class IsExpressionNode extends ExpressionNode {

    public final ExpressionNode expression;
    public final Token keyword;
    public final PatternNode pattern;

    public IsExpressionNode(ExpressionNode expression, Token keyword, PatternNode pattern) {
        super(ParserNodeType.IS_EXPRESSION, TextRange.combine(expression, pattern));
        this.expression = expression;
        this.keyword = keyword;
        this.pattern = pattern;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(expression, keyword, pattern);
    }
}