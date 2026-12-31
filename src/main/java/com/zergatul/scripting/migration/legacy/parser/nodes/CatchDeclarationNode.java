package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.lexer.ValueToken;

import java.util.List;

public class CatchDeclarationNode extends ParserNode {

    public final Token openParen;
    public final ValueToken identifier;
    public final Token closeParen;

    public CatchDeclarationNode(Token openParen, ValueToken identifier, Token closeParen) {
        super(ParserNodeType.CATCH_DECLARATION, TextRange.combine(openParen, closeParen));
        this.openParen = openParen;
        this.identifier = identifier;
        this.closeParen = closeParen;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(openParen, identifier, closeParen);
    }

    @Override
    public boolean isOpen() {
        return closeParen.isMissing();
    }
}