package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class ReturnStatementNode extends StatementNode {

    public final Token keyword;
    @Nullable
    public final ExpressionNode expression;
    public final Token semicolon;

    public ReturnStatementNode(
            Token keyword,
            @Nullable ExpressionNode expression,
            Token semicolon
    ) {
        super(ParserNodeType.RETURN_STATEMENT, TextRange.combine(keyword, semicolon));
        this.keyword = keyword;
        this.expression = expression;
        this.semicolon = semicolon;
    }

    @Override
    public List<Locatable> getChildNodes() {
        if (expression != null) {
            return List.of(keyword, expression, semicolon);
        } else {
            return List.of(keyword, semicolon);
        }
    }
}