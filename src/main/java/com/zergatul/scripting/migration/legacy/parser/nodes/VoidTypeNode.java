package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class VoidTypeNode extends TypeNode {

    public final Token token;

    public VoidTypeNode(Token token) {
        super(ParserNodeType.VOID_TYPE, token.getRange());
        this.token = token;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}