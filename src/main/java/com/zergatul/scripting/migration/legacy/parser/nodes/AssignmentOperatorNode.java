package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.parser.AssignmentOperator;

import java.util.List;

public class AssignmentOperatorNode extends ParserNode {

    public final Token token;
    public final AssignmentOperator operator;

    public AssignmentOperatorNode(Token token, AssignmentOperator operator, TextRange range) {
        super(ParserNodeType.ASSIGNMENT_OPERATOR, range);
        this.token = token;
        this.operator = operator;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}