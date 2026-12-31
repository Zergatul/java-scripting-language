package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class ContinueStatementNode extends StatementNode {

    public final Token keyword;
    public final Token semicolon;

    public ContinueStatementNode(Token keyword, Token semicolon) {
        super(ParserNodeType.CONTINUE_STATEMENT,  TextRange.combine(keyword, semicolon));
        this.keyword = keyword;
        this.semicolon = semicolon;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, semicolon);
    }
}