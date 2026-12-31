package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ForLoopStatementNode extends StatementNode {

    public final Token keyword;
    public final Token openParen;
    public final @Nullable StatementNode init;
    public final Token semicolon1;
    public final @Nullable ExpressionNode condition;
    public final Token semicolon2;
    public final @Nullable StatementNode update;
    public final Token closeParen;
    public final StatementNode body;

    public ForLoopStatementNode(
            Token keyword,
            Token openParen,
            @Nullable StatementNode init,
            Token semicolon1,
            @Nullable ExpressionNode condition,
            Token semicolon2,
            @Nullable StatementNode update,
            Token closeParen,
            StatementNode body
    ) {
        super(ParserNodeType.FOR_LOOP_STATEMENT, TextRange.combine(keyword, body));
        this.keyword = keyword;
        this.openParen = openParen;
        this.init = init;
        this.semicolon1 = semicolon1;
        this.condition = condition;
        this.semicolon2 = semicolon2;
        this.update = update;
        this.closeParen = closeParen;
        this.body = body;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(keyword);
        nodes.add(openParen);
        if (init != null) {
            nodes.add(init);
        }
        nodes.add(semicolon1);
        if (condition != null) {
            nodes.add(condition);
        }
        nodes.add(semicolon2);
        if (update != null) {
            nodes.add(update);
        }
        nodes.add(closeParen);
        nodes.add(body);
        return nodes;
    }
}