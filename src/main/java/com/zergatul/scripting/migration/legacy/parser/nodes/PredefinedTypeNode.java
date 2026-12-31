package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.parser.PredefinedType;

import java.util.List;

public class PredefinedTypeNode extends TypeNode {

    public final Token token;
    public final PredefinedType type;

    public PredefinedTypeNode(Token token, PredefinedType type) {
        super(ParserNodeType.PREDEFINED_TYPE, token.getRange());
        this.token = token;
        this.type = type;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}