package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.ValueToken;

import java.util.List;

public class CustomTypeNode extends TypeNode {

    public final ValueToken token;
    public final String value;

    public CustomTypeNode(ValueToken token) {
        super(ParserNodeType.CUSTOM_TYPE, token.getRange());
        this.token = token;
        this.value = token.value;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}