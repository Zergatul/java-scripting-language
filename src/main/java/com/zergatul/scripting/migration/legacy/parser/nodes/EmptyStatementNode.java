package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class EmptyStatementNode extends StatementNode {

    public final Token semicolon;

    public EmptyStatementNode(Token semicolon) {
        super(ParserNodeType.EMPTY_STATEMENT, semicolon.getRange());
        this.semicolon = semicolon;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(semicolon);
    }
}