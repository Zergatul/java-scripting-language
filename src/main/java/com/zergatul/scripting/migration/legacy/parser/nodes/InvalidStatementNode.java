package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class InvalidStatementNode extends StatementNode {

    public InvalidStatementNode(TextRange range) {
        super(ParserNodeType.INVALID_STATEMENT, range);
        if (!range.isEmpty()) {
            throw new InternalException();
        }
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of();
    }

    @Override
    public StatementNode updateWithSemicolon(Token semicolon) {
        return new InvalidStatementNode(TextRange.combine(getRange(), semicolon.getRange()));
    }
}