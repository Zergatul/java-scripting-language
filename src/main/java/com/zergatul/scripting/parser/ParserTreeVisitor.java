package com.zergatul.scripting.parser;

import com.zergatul.scripting.parser.nodes.*;

public abstract class ParserTreeVisitor {

    public void explicitVisit(TypeArgumentListNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ArgumentsListNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ArrayCreationExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ArrayInitializerExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ParameterizedTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ParenthesizedTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(FunctionTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(FunctionTypeParameterNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ArrayTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(AssignmentOperatorNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(AssignmentStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(AwaitExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(BaseExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(BinaryExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(BinaryOperatorNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(BlockStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(BooleanLiteralExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(BreakStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(CatchClauseNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(CatchDeclarationNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(CharLiteralExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ClassOperatorOverloadNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ClassConstructorNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ClassFieldNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ClassMethodNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ClassNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(CollectionExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(CompilationUnitNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(CompilationUnitMembersListNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ConditionalExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ConstantPatternNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ConstructorInitializerNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ContinueStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(CustomTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(EmptyStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ExpressionStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ExtensionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ExpressionUnitNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(FinallyClauseNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(FloatLiteralExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ForEachLoopStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ForLoopStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(FunctionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(JavaQualifiedTypeNameNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ImportNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(JavaTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(IfStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(IndexExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(IntegerLiteralExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(Integer64LiteralExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(InvalidExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(InvalidMetaExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(InvalidStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(InvalidTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(InvocationExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(LambdaExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(LetTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(MemberAccessExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(MetaCastExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(MetaTypeExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(MetaTypeOfExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ModifiersNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(NameExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(NotPatternNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ObjectCreationExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ParameterListNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ParameterNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ParenthesizedExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(PostfixStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(PredefinedTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(RefArgumentExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(RefTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ReturnStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(StatementsListNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(StaticVariableNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(StaticReferenceNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(StringLiteralExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ThisExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ThrowExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(ThrowStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(TryStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(TypeCastExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(TypePatternNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(IsExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(UnaryExpressionNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(UnaryOperatorNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(VariableDeclarationNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(VoidTypeNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void explicitVisit(WhileLoopStatementNode node) {
        visit(node);
        node.acceptChildren(this);
    }

    public void visit(TypeArgumentListNode node) {}
    public void visit(ArgumentsListNode node) {}
    public void visit(ArrayCreationExpressionNode node) {}
    public void visit(ArrayInitializerExpressionNode node) {}
    public void visit(ParameterizedTypeNode node) {}
    public void visit(ParenthesizedTypeNode node) {}
    public void visit(FunctionTypeNode node) {}
    public void visit(FunctionTypeParameterNode node) {}
    public void visit(ArrayTypeNode node) {}
    public void visit(AssignmentOperatorNode node) {}
    public void visit(AssignmentStatementNode node) {}
    public void visit(AwaitExpressionNode node) {}
    public void visit(BaseExpressionNode node) {}
    public void visit(BinaryExpressionNode node) {}
    public void visit(BinaryOperatorNode node) {}
    public void visit(BlockStatementNode node) {}
    public void visit(BooleanLiteralExpressionNode node) {}
    public void visit(BreakStatementNode node) {}
    public void visit(CatchClauseNode node) {}
    public void visit(CatchDeclarationNode node) {}
    public void visit(CharLiteralExpressionNode node) {}
    public void visit(ClassOperatorOverloadNode node) {}
    public void visit(ClassConstructorNode node) {}
    public void visit(ClassFieldNode node) {}
    public void visit(ClassMethodNode node) {}
    public void visit(ClassNode node) {}
    public void visit(CollectionExpressionNode node) {}
    public void visit(CompilationUnitNode node) {}
    public void visit(CompilationUnitMembersListNode node) {}
    public void visit(ConditionalExpressionNode node) {}
    public void visit(ConstantPatternNode node) {}
    public void visit(ConstructorInitializerNode node) {}
    public void visit(ContinueStatementNode node) {}
    public void visit(CustomTypeNode node) {}
    public void visit(EmptyStatementNode node) {}
    public void visit(ExpressionStatementNode node) {}
    public void visit(ExtensionNode node) {}
    public void visit(ExpressionUnitNode node) {}
    public void visit(FinallyClauseNode node) {}
    public void visit(FloatLiteralExpressionNode node) {}
    public void visit(ForEachLoopStatementNode node) {}
    public void visit(ForLoopStatementNode node) {}
    public void visit(FunctionNode node) {}
    public void visit(JavaQualifiedTypeNameNode node) {}
    public void visit(ImportNode node) {}
    public void visit(JavaTypeNode node) {}
    public void visit(IfStatementNode node) {}
    public void visit(IndexExpressionNode node) {}
    public void visit(IntegerLiteralExpressionNode node) {}
    public void visit(Integer64LiteralExpressionNode node) {}
    public void visit(InvalidMetaExpressionNode node) {}
    public void visit(InvalidExpressionNode node) {}
    public void visit(InvalidStatementNode node) {}
    public void visit(InvalidTypeNode node) {}
    public void visit(InvocationExpressionNode node) {}
    public void visit(LambdaExpressionNode node) {}
    public void visit(LetTypeNode node) {}
    public void visit(MemberAccessExpressionNode node) {}
    public void visit(MetaCastExpressionNode node) {}
    public void visit(MetaTypeExpressionNode node) {}
    public void visit(MetaTypeOfExpressionNode node) {}
    public void visit(ModifiersNode node) {}
    public void visit(ObjectCreationExpressionNode node) {}
    public void visit(NameExpressionNode node) {}
    public void visit(NotPatternNode node) {}
    public void visit(ParameterListNode node) {}
    public void visit(ParameterNode node) {}
    public void visit(ParenthesizedExpressionNode node) {}
    public void visit(PostfixStatementNode node) {}
    public void visit(PredefinedTypeNode node) {}
    public void visit(RefArgumentExpressionNode node) {}
    public void visit(RefTypeNode node) {}
    public void visit(ReturnStatementNode node) {}
    public void visit(StatementsListNode node) {}
    public void visit(StaticVariableNode node) {}
    public void visit(StaticReferenceNode node) {}
    public void visit(StringLiteralExpressionNode node) {}
    public void visit(ThisExpressionNode node) {}
    public void visit(ThrowExpressionNode node) {}
    public void visit(ThrowStatementNode node) {}
    public void visit(TryStatementNode node) {}
    public void visit(TypeCastExpressionNode node) {}
    public void visit(TypePatternNode node) {}
    public void visit(IsExpressionNode node) {}
    public void visit(UnaryExpressionNode node) {}
    public void visit(UnaryOperatorNode node) {}
    public void visit(VariableDeclarationNode node) {}
    public void visit(VoidTypeNode node) {}
    public void visit(WhileLoopStatementNode node) {}
}