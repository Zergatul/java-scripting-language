package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class RefArgumentExpressionNode extends ExpressionNode {

    public final Token keyword;
    public final NameExpressionNode name;

    public RefArgumentExpressionNode(Token keyword, NameExpressionNode name) {
        super(ParserNodeType.REF_ARGUMENT_EXPRESSION, TextRange.combine(keyword, name));
        this.keyword = keyword;
        this.name = name;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, name);
    }
}