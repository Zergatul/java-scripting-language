package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class WhileLoopStatementNode extends StatementNode {

    public final Token keyword;
    public final Token openParen;
    public final ExpressionNode condition;
    public final Token closeParen;
    public final StatementNode body;

    public WhileLoopStatementNode(Token keyword, Token openParen, ExpressionNode condition, Token closeParen, StatementNode body) {
        super(ParserNodeType.WHILE_LOOP_STATEMENT, TextRange.combine(keyword, body));
        this.keyword = keyword;
        this.openParen = openParen;
        this.condition = condition;
        this.closeParen = closeParen;
        this.body = body;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, openParen, condition, closeParen, body);
    }
}