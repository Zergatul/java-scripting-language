package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class InvalidTypeNode extends TypeNode {

    public final Token token;

    public InvalidTypeNode(Token token) {
        super(ParserNodeType.INVALID_TYPE, token.getRange());
        this.token = token;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}