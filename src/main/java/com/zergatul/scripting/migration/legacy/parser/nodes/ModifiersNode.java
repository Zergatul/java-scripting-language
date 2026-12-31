package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class ModifiersNode extends ParserNode {

    public final List<Token> tokens;

    public ModifiersNode(List<Token> tokens, TextRange range) {
        super(ParserNodeType.MODIFIERS, range);
        this.tokens = tokens;
    }

    public boolean hasMethodModifiers() {
        for (Token token : tokens) {
            switch (token.getTokenType()) {
                case ASYNC, ABSTRACT, OVERRIDE, VIRTUAL: return true;
            }
        }
        return false;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.copyOf(tokens);
    }
}