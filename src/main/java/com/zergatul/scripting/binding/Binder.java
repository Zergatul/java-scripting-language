package com.zergatul.scripting.binding;

import com.zergatul.scripting.*;
import com.zergatul.scripting.binding.nodes.*;
import com.zergatul.scripting.compiler.*;
import com.zergatul.scripting.compiler.frames.Frame;
import com.zergatul.scripting.compiler.frames.LoopFrame;
import com.zergatul.scripting.compiler.frames.TryCatchFrame;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.parser.*;
import com.zergatul.scripting.binding.nodes.BoundNodeType;
import com.zergatul.scripting.parser.nodes.*;
import com.zergatul.scripting.symbols.*;
import com.zergatul.scripting.type.*;
import com.zergatul.scripting.type.JavaInvocable.CallbackReturn;
import com.zergatul.scripting.type.operation.*;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Label;

import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class Binder {

    private final String code;
    private final List<DiagnosticMessage> diagnostics;
    private final CompilationParameters parameters;
    private final DeclarationTable declarationTable;
    private final JavaTypeResolver javaTypes;
    private final Map<ImportNode, BoundImportNode> imports = new HashMap<>();
    private CompilerContext context;
    private final @Nullable List<BoundExpressionNode> inferredReturns;
    private @Nullable Frame trialLambdaFrame;
    private final Map<LambdaExpressionNode, Trials<LambdaTrial>> lambdaTrials;
    private final Map<ExpressionNode, Trials<ArgumentTrial>> argumentTrials;
    private boolean failedNestedCall;
    private boolean targetDependentReturn;

    public Binder(String code, List<DiagnosticMessage> diagnostics, CompilationParameters parameters) {
        this.code = code;
        this.diagnostics = diagnostics;
        this.parameters = parameters;
        this.declarationTable = new DeclarationTable();
        this.context = parameters.getContext();
        this.javaTypes = new JavaTypeResolver(context, parameters, diagnostics);
        this.inferredReturns = null;
        this.lambdaTrials = new IdentityHashMap<>();
        this.argumentTrials = new IdentityHashMap<>();
    }

    private Binder(Binder source) {
        this.code = source.code;
        this.diagnostics = new ArrayList<>();
        this.parameters = source.parameters;
        this.declarationTable = source.declarationTable;
        this.context = source.context;
        this.javaTypes = new JavaTypeResolver(source.javaTypes, diagnostics);
        this.inferredReturns = new ArrayList<>();
        this.lambdaTrials = source.lambdaTrials;
        this.argumentTrials = source.argumentTrials;
    }

    public static BinderOutput bind(ParserOutput input, CompilationParameters parameters) {
        Binder binder = new Binder(input.code(), input.diagnostics(), parameters);
        BoundCompilationUnitNode unit = binder.bindCompilationUnit(input.unit());
        binder.javaTypes.validateBounds();
        return new BinderOutput(binder.code, unit, binder.context, binder.diagnostics);
    }

    public static BinderExpressionOutput bind(ParserExpressionOutput input, CompilationParameters parameters) {
        Binder binder = new Binder(input.code(), input.diagnostics(), parameters);
        BoundExpressionUnitNode unit = binder.bindExpressionUnit(input.unit());
        binder.javaTypes.validateBounds();
        return new BinderExpressionOutput(binder.code, unit, binder.context, binder.diagnostics);
    }

    private BoundCompilationUnitNode bindCompilationUnit(CompilationUnitNode node) {
        buildDeclarationTable(node);
        List<BoundCompilationUnitMemberNode> members = bindCompilationUnitMembers(node.members.members);
        pushFunctionScope(
                parameters.getReturnType(),
                parameters.isAsync(),
                parameters.getEntryPoint().getMethodName());
        parameters.addFunctionalInterfaceParameters(context);
        BoundStatementsListNode statements = bindStatementList(node.statements);
        if (parameters.getReturnType() != SVoidType.instance && parameters.getReturnType() != SUnknown.instance &&
                new ControlFlowAnalyzer().analyzeStatements(statements.statements) == FlowResult.CONTINUES) {
            addDiagnostic(BinderErrors.NotAllPathReturnValue, node.end);
        }
        popScope();
        return new BoundCompilationUnitNode(
                node,
                new BoundCompilationUnitMembersListNode(node.members, members),
                statements);
    }

    private BoundExpressionUnitNode bindExpressionUnit(ExpressionUnitNode node) {
        pushFunctionScope(SVoidType.instance, false, "evaluate");
        BoundExpressionNode expression = bindExpression(node.expression);
        popScope();
        return new BoundExpressionUnitNode(expression);
    }

    private List<BoundCompilationUnitMemberNode> bindCompilationUnitMembers(List<CompilationUnitMemberNode> nodes) {
        List<BoundCompilationUnitMemberNode> boundMembers = new ArrayList<>();
        for (CompilationUnitMemberNode member : nodes) {
            boundMembers.add(switch (member.getNodeType()) {
                case STATIC_VARIABLE -> bindStaticVariable((StaticVariableNode) member);
                case FUNCTION -> bindFunction((FunctionNode) member);
                case CLASS_DECLARATION -> bindClass((ClassNode) member);
                case EXTENSION_DECLARATION -> bindExtension((ExtensionNode) member);
                case IMPORT -> imports.get((ImportNode) member);
                case TYPE_ALIAS -> bindTypeAlias((TypeAliasNode) member);
                default -> throw new InternalException();
            });
        }
        return boundMembers;
    }

    private BoundStaticVariableNode bindStaticVariable(StaticVariableNode staticVariableNode) {
        StaticVariableDeclaration declaration = declarationTable.getStaticVariableDeclaration(staticVariableNode);

        BoundTypeNode typeNode = declaration.typeNode();
        SType variableType = typeNode.type;
        DeclaredStaticVariable variable = new DeclaredStaticVariable(declaration.name(), variableType, staticVariableNode.name.getRange());
        SymbolRef symbolRef = new ImmutableSymbolRef(variable);
        if (!declaration.hasError()) {
            context.addStaticSymbol(declaration.name(), symbolRef);
        }

        BoundExpressionNode expression;
        if (staticVariableNode.expression != null) {
            expression = bindAndConvert(staticVariableNode.expression, variableType);
        } else {
            if (variableType != SUnknown.instance && !variableType.hasDefaultValue()) {
                addDiagnostic(BinderErrors.NoDefaultValue, staticVariableNode, variableType);
            }
            expression = null;
        }

        BoundNameExpressionNode name = new BoundNameExpressionNode(staticVariableNode.name, symbolRef);

        return new BoundStaticVariableNode(
                staticVariableNode,
                typeNode,
                name,
                expression);
    }

    private BoundFunctionDeclarationNode bindFunction(FunctionNode functionNode) {
        FunctionDeclaration declaration = declarationTable.getFunctionDeclaration(functionNode);

        pushStaticFunctionScope(declaration.getReturnType(), declaration.isAsync(), declaration.getName());
        addParametersToContext(declaration.getParameters());

        if (!declaration.getGroup().hasError()) {
            SymbolRef groupSymbolRef = declaration.getGroup().getSymbolRef();
            if (!context.getParent().getStaticSymbols().contains(groupSymbolRef)) {
                context.getParent().addStaticSymbol(declaration.getName(), groupSymbolRef);
            }
        }

        BoundNameExpressionNode name = new BoundNameExpressionNode(functionNode.name, declaration.getSymbolRef());

        BoundStatementNode statement;
        if (declaration.getReturnType() != SVoidType.instance && functionNode.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            statement = rewriteAsReturnStatement((ExpressionStatementNode) functionNode.body, declaration.getReturnType());
        } else {
            statement = bindStatement(functionNode.body);

            if (declaration.getReturnType() != SVoidType.instance && declaration.getReturnType() != SUnknown.instance) {
                if (new ControlFlowAnalyzer().analyzeStatement(statement) == FlowResult.CONTINUES) {
                    BlockStatementNode block = (BlockStatementNode) functionNode.body;
                    addDiagnostic(BinderErrors.NotAllPathReturnValue, block.closeBrace);
                }
            }
        }

        BoundFunctionDeclarationNode boundFunction = new BoundFunctionDeclarationNode(
                functionNode,
                declaration.getReturnTypeNode(),
                name,
                declaration.getParameters(),
                statement,
                context.getLifted());

        popScope();

        return boundFunction;
    }

    private BoundClassNode bindClass(ClassNode classNode) {
        ClassDeclaration declaration = declarationTable.getClassDeclaration(classNode);

        BoundNameExpressionNode name = new BoundNameExpressionNode(classNode.name, declaration.getSymbolRef());
        List<BoundClassMemberNode> members = new ArrayList<>();
        pushClassScope(declaration.getDeclaredType());

        for (ClassMemberNode member : classNode.members) {
            members.add(switch (member.getNodeType()) {
                case CLASS_FIELD -> bindClassField(declaration, (ClassFieldNode) member);
                case CLASS_CONSTRUCTOR -> bindClassConstructor(declaration, (ClassConstructorNode) member);
                case CLASS_METHOD -> bindClassMethod(declaration, (ClassMethodNode) member);
                case CLASS_OPERATOR_OVERLOAD -> bindClassOperatorOverload(declaration, (ClassOperatorOverloadNode) member);
                default -> throw new InternalException();
            });
        }

        // add default constructor if we have zero constructors defined
        ConstructorReference defaultBaseConstructor = null;
        if (members.stream().noneMatch(m -> m.getNodeType() == BoundNodeType.CLASS_CONSTRUCTOR)) {
            SType baseType = declaration.getDeclaredType().getBaseType();
            if (baseType != SUnknown.instance && !baseType.isInterface()) {
                defaultBaseConstructor = baseType.getConstructors().stream()
                        .filter(this::isConstructorAccessibleFromSubclass)
                        .filter(c -> c.getParameters().isEmpty())
                        .findFirst()
                        .orElse(null);
                if (defaultBaseConstructor == null) {
                    addDiagnostic(BinderErrors.BaseClassNoParameterlessConstructor, classNode.name);
                }
            }
        }

        popScope();

        return new BoundClassNode(classNode, name, declaration.getBaseTypeNodes(), members, defaultBaseConstructor);
    }

    private BoundClassFieldNode bindClassField(ClassDeclaration classDeclaration, ClassFieldNode fieldNode) {
        ClassFieldDeclaration fieldDeclaration = classDeclaration.getFieldDeclaration(fieldNode);

        BoundNameExpressionNode name = new BoundNameExpressionNode(fieldNode.name, fieldDeclaration.getSymbolRef());
        return new BoundClassFieldNode(fieldNode, fieldDeclaration.getPropertyReference(), fieldDeclaration.getTypeNode(), name);
    }

    private BoundClassConstructorNode bindClassConstructor(ClassDeclaration classDeclaration, ClassConstructorNode constructorNode) {
        ClassConstructorDeclaration constructorDeclaration = classDeclaration.getConstructorDeclaration(constructorNode);

        pushConstructorScope();

        addParametersToContext(constructorDeclaration.getParameters());
        BoundConstructorInitializerNode initializer = bindConstructorInitializer(constructorNode);
        BoundStatementNode body = bindStatement(constructorNode.body);
        List<LiftedVariable> lifted = context.getLifted();

        popScope();

        return new BoundClassConstructorNode(
                constructorNode,
                (SMethodFunction) constructorDeclaration.getSymbolRef().get().getType(),
                constructorDeclaration.getConstructorReference(),
                constructorDeclaration.getParameters(),
                initializer,
                body,
                lifted);
    }

    private BoundConstructorInitializerNode bindConstructorInitializer(ClassConstructorNode constructorNode) {
        if (constructorNode.initializer != null) {
            boolean isBaseCall;
            if (constructorNode.initializer.keyword.is(TokenType.THIS)) {
                isBaseCall = false;
            } else if (constructorNode.initializer.keyword.is(TokenType.BASE)) {
                isBaseCall = true;
            } else {
                throw new InternalException();
            }

            SType constructorOwner = isBaseCall ? context.getClassType().getBaseType() : context.getClassType();
            List<ConstructorReference> candidates = constructorOwner.getConstructors();
            if (isBaseCall) {
                candidates = candidates.stream()
                        .filter(this::isConstructorAccessibleFromSubclass)
                        .toList();
            }
            var result = bindConstructorArguments(constructorNode.initializer, constructorNode.initializer.arguments,
                    constructorOwner, candidates, false, null);

            return new BoundConstructorInitializerNode(
                    constructorNode.initializer,
                    result.argumentsListNode,
                    result.invocable);
        } else {
            SType baseType = context.getClassType().getBaseType();
            if (baseType.isInterface()) {
                baseType = SJavaObject.instance;
            }

            ConstructorReference constructor = baseType.getConstructors().stream()
                    .filter(this::isConstructorAccessibleFromSubclass)
                    .filter(c -> c.getParameters().isEmpty())
                    .findFirst()
                    .orElse(null);
            if (constructor != null) {
                return new BoundConstructorInitializerNode(
                        SyntaxFactory.missingConstructorInitializer(),
                        new BoundArgumentsListNode(SyntaxFactory.missingArgumentList(), List.of()),
                        constructor);
            } else {
                addDiagnostic(BinderErrors.BaseClassNoParameterlessConstructor, constructorNode.keyword);
                return new BoundConstructorInitializerNode(
                        SyntaxFactory.missingConstructorInitializer(),
                        new BoundArgumentsListNode(SyntaxFactory.missingArgumentList(), List.of()),
                        UnknownConstructorReference.instance);
            }
        }
    }

    private BoundClassMethodNode bindClassMethod(ClassDeclaration classDeclaration, ClassMethodNode methodNode) {
        ClassMethodDeclaration methodDeclaration = classDeclaration.getMethodDeclaration(methodNode);

        SType returnType = methodDeclaration.getTypeNode().type;

        pushMethodScope(returnType, methodDeclaration.isAsync(), methodNode.name.value);
        addParametersToContext(methodDeclaration.getParameters());

        BoundStatementNode body;
        if (returnType != SVoidType.instance && methodNode.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            body = rewriteAsReturnStatement((ExpressionStatementNode) methodNode.body, returnType);
        } else {
            body = bindStatement(methodNode.body);
        }

        List<LiftedVariable> lifted = context.getLifted();

        popScope();

        if (returnType != SVoidType.instance && returnType != SUnknown.instance) {
            if (new ControlFlowAnalyzer().analyzeStatement(body) == FlowResult.CONTINUES) {
                addDiagnostic(BinderErrors.NotAllPathReturnValue, body);
            }
        }

        BoundNameExpressionNode name = new BoundNameExpressionNode(methodNode.name, methodDeclaration.getSymbolRef());
        return new BoundClassMethodNode(
                methodNode,
                (SMethodFunction) methodDeclaration.getSymbolRef().get().getType(),
                methodDeclaration.getMethodReference(),
                methodDeclaration.getTypeNode(),
                name,
                methodDeclaration.getParameters(),
                body,
                lifted);
    }

    private BoundClassOperatorOverloadNode bindClassOperatorOverload(ClassDeclaration classDeclaration, ClassOperatorOverloadNode operatorOverloadNode) {
        ClassUnaryOperationDeclaration unaryOperationDeclaration = classDeclaration.getUnaryOperationDeclaration(operatorOverloadNode);
        ClassBinaryOperationDeclaration binaryOperationDeclaration = classDeclaration.getBinaryOperationDeclaration(operatorOverloadNode);

        if (unaryOperationDeclaration == null && binaryOperationDeclaration == null) {
            throw new InternalException();
        }

        if (unaryOperationDeclaration != null) {
            return bindClassUnaryOperatorOverload(unaryOperationDeclaration, operatorOverloadNode);
        } else {
            return bindClassBinaryOperatorOverload(binaryOperationDeclaration, operatorOverloadNode);
        }
    }

    private BoundClassUnaryOperationNode bindClassUnaryOperatorOverload(ClassUnaryOperationDeclaration unaryOperationDeclaration, ClassOperatorOverloadNode operatorOverloadNode) {
        SType returnType = unaryOperationDeclaration.getReturnType();

        pushStaticMethodScope(returnType, unaryOperationDeclaration.getMethodRef().getName());
        addParametersToContext(unaryOperationDeclaration.getParameters());

        BoundStatementNode body;
        if (operatorOverloadNode.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            body = rewriteAsReturnStatement((ExpressionStatementNode) operatorOverloadNode.body, returnType);
        } else {
            body = bindStatement(operatorOverloadNode.body);
        }

        List<LiftedVariable> lifted = context.getLifted();

        popScope();

        if (returnType != SUnknown.instance) {
            if (new ControlFlowAnalyzer().analyzeStatement(body) == FlowResult.CONTINUES) {
                addDiagnostic(BinderErrors.NotAllPathReturnValue, body);
            }
        }

        return new BoundClassUnaryOperationNode(
                operatorOverloadNode,
                (SMethodFunction) unaryOperationDeclaration.getSymbolRef().get().getType(),
                unaryOperationDeclaration.getMethodRef(),
                unaryOperationDeclaration.getOperator(),
                unaryOperationDeclaration.getReturnTypeNode(),
                unaryOperationDeclaration.getParameters(),
                body,
                lifted);
    }

    private BoundClassBinaryOperationNode bindClassBinaryOperatorOverload(ClassBinaryOperationDeclaration binaryOperationDeclaration, ClassOperatorOverloadNode operatorOverloadNode) {
        SType returnType = binaryOperationDeclaration.getReturnType();

        if (!binaryOperationDeclaration.getOperator().canBeOverloaded()) {
            addDiagnostic(BinderErrors.BinaryOperatorCannotBeOverloaded, operatorOverloadNode.operator, binaryOperationDeclaration.getOperator());
        } else {
            if (binaryOperationDeclaration.getOperator().isBooleanOnlyResult() && !returnType.equals(SBoolean.instance)) {
                addDiagnostic(BinderErrors.BinaryOperatorCanReturnBooleanOnly, operatorOverloadNode.returnType, binaryOperationDeclaration.getOperator());
            }
        }

        pushStaticMethodScope(returnType, binaryOperationDeclaration.getMethodRef().getName());
        addParametersToContext(binaryOperationDeclaration.getParameters());

        BoundStatementNode body;
        if (operatorOverloadNode.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            body = rewriteAsReturnStatement((ExpressionStatementNode) operatorOverloadNode.body, returnType);
        } else {
            body = bindStatement(operatorOverloadNode.body);
        }

        List<LiftedVariable> lifted = context.getLifted();

        popScope();

        if (returnType != SUnknown.instance) {
            if (new ControlFlowAnalyzer().analyzeStatement(body) == FlowResult.CONTINUES) {
                addDiagnostic(BinderErrors.NotAllPathReturnValue, body);
            }
        }

        return new BoundClassBinaryOperationNode(
                operatorOverloadNode,
                (SMethodFunction) binaryOperationDeclaration.getSymbolRef().get().getType(),
                binaryOperationDeclaration.getMethodRef(),
                binaryOperationDeclaration.getOperator(),
                binaryOperationDeclaration.getReturnTypeNode(),
                binaryOperationDeclaration.getParameters(),
                body,
                lifted);
    }

    private BoundExtensionNode bindExtension(ExtensionNode extensionNode) {
        ExtensionDeclaration declaration = declarationTable.getExtensionDeclaration(extensionNode);

        List<BoundExtensionMemberNode> members = new ArrayList<>();
        pushExtensionScope(declaration.getBaseType());

        for (ClassMemberNode memberNode : extensionNode.members) {
            switch (memberNode.getNodeType()) {
                case CLASS_METHOD -> members.add(bindExtensionMethod(declaration, (ClassMethodNode) memberNode));
                case CLASS_OPERATOR_OVERLOAD -> members.add(bindExtensionOperationOverload(declaration, (ClassOperatorOverloadNode) memberNode));
                default -> throw new InternalException();
            }
        }

        popScope();
        return new BoundExtensionNode(extensionNode, declaration.getTypeNode(), members);
    }

    private BoundExtensionMethodNode bindExtensionMethod(ExtensionDeclaration declaration, ClassMethodNode methodNode) {
        ClassMethodDeclaration methodDeclaration = declaration.getMethodDeclaration(methodNode);

        SType returnType = methodDeclaration.getTypeNode().type;

        pushMethodScope(
                returnType,
                methodDeclaration.isAsync(),
                methodDeclaration.getMethodReference().getInternalName());
        addParametersToContext(methodDeclaration.getParameters());

        BoundStatementNode body;
        if (returnType != SVoidType.instance && methodNode.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            body = rewriteAsReturnStatement((ExpressionStatementNode) methodNode.body, returnType);
        } else {
            body = bindStatement(methodNode.body);
        }

        List<LiftedVariable> lifted = context.getLifted();

        popScope();

        if (returnType != SVoidType.instance && returnType != SUnknown.instance) {
            if (new ControlFlowAnalyzer().analyzeStatement(body) == FlowResult.CONTINUES) {
                addDiagnostic(BinderErrors.NotAllPathReturnValue, body);
            }
        }

        BoundNameExpressionNode name = new BoundNameExpressionNode(methodNode.name, methodDeclaration.getSymbolRef());
        return new BoundExtensionMethodNode(
                methodNode,
                (SMethodFunction) methodDeclaration.getSymbolRef().get().getType(),
                methodDeclaration.getMethodReference(),
                methodDeclaration.getTypeNode(),
                name,
                methodDeclaration.getParameters(),
                body,
                lifted);
    }

    private BoundExtensionOperatorOverloadNode bindExtensionOperationOverload(ExtensionDeclaration declaration, ClassOperatorOverloadNode overloadNode) {
        ExtensionUnaryOperationDeclaration unaryOperationDeclaration = declaration.getUnaryOperationDeclaration(overloadNode);
        ExtensionBinaryOperationDeclaration binaryOperationDeclaration = declaration.getBinaryOperationDeclaration(overloadNode);

        if (unaryOperationDeclaration == null && binaryOperationDeclaration == null) {
            throw new InternalException();
        }

        if (unaryOperationDeclaration != null) {
            return bindExtensionUnaryOperatorOverload(unaryOperationDeclaration, overloadNode);
        } else {
            return bindExtensionBinaryOperatorOverload(binaryOperationDeclaration, overloadNode);
        }
    }

    private BoundExtensionUnaryOperationNode bindExtensionUnaryOperatorOverload(ExtensionUnaryOperationDeclaration unaryOperationDeclaration, ClassOperatorOverloadNode operatorOverloadNode) {
        SType returnType = unaryOperationDeclaration.getReturnType();

        pushStaticMethodScope(
                returnType,
                unaryOperationDeclaration.getOperation() instanceof ExtensionUnaryOperation operation ? operation.getInternalName() : "");
        addParametersToContext(unaryOperationDeclaration.getParameters());

        BoundStatementNode body;
        if (operatorOverloadNode.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            body = rewriteAsReturnStatement((ExpressionStatementNode) operatorOverloadNode.body, returnType);
        } else {
            body = bindStatement(operatorOverloadNode.body);
        }

        List<LiftedVariable> lifted = context.getLifted();

        popScope();

        if (returnType != SUnknown.instance) {
            if (new ControlFlowAnalyzer().analyzeStatement(body) == FlowResult.CONTINUES) {
                addDiagnostic(BinderErrors.NotAllPathReturnValue, body);
            }
        }

        return new BoundExtensionUnaryOperationNode(
                operatorOverloadNode,
                unaryOperationDeclaration.getOperation(),
                unaryOperationDeclaration.getReturnTypeNode(),
                unaryOperationDeclaration.getParameters(),
                body,
                lifted);
    }

    private BoundExtensionBinaryOperationNode bindExtensionBinaryOperatorOverload(ExtensionBinaryOperationDeclaration binaryOperationDeclaration, ClassOperatorOverloadNode operatorOverloadNode) {
        SType returnType = binaryOperationDeclaration.getReturnType();

        if (!binaryOperationDeclaration.getOperation().getOperator().canBeOverloaded()) {
            addDiagnostic(BinderErrors.BinaryOperatorCannotBeOverloaded, operatorOverloadNode.operator, binaryOperationDeclaration.getOperation().getOperator());
        } else {
            if (binaryOperationDeclaration.getOperation().getOperator().isBooleanOnlyResult() && !returnType.equals(SBoolean.instance)) {
                addDiagnostic(BinderErrors.BinaryOperatorCanReturnBooleanOnly, operatorOverloadNode.returnType, binaryOperationDeclaration.getOperation().getOperator());
            }
        }

        pushStaticMethodScope(
                returnType,
                binaryOperationDeclaration.getOperation() instanceof ExtensionBinaryOperation operation ? operation.getInternalName() : "");
        addParametersToContext(binaryOperationDeclaration.getParameters());

        BoundStatementNode body;
        if (operatorOverloadNode.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            body = rewriteAsReturnStatement((ExpressionStatementNode) operatorOverloadNode.body, returnType);
        } else {
            body = bindStatement(operatorOverloadNode.body);
        }

        List<LiftedVariable> lifted = context.getLifted();

        popScope();

        if (returnType != SUnknown.instance) {
            if (new ControlFlowAnalyzer().analyzeStatement(body) == FlowResult.CONTINUES) {
                addDiagnostic(BinderErrors.NotAllPathReturnValue, body);
            }
        }

        return new BoundExtensionBinaryOperationNode(
                operatorOverloadNode,
                binaryOperationDeclaration.getOperation(),
                binaryOperationDeclaration.getReturnTypeNode(),
                binaryOperationDeclaration.getParameters(),
                body,
                lifted);
    }

    private BoundTypeAliasNode bindTypeAlias(TypeAliasNode typeAliasNode) {
        TypeAliasDeclaration declaration = declarationTable.getTypeAliasDeclaration(typeAliasNode);
        return declaration.getBound();
    }

    private BoundParameterListNode bindParameterList(ParameterListNode node) {
        List<BoundParameterNode> parameters = new ArrayList<>(node.parameters.size());
        for (ParameterNode parameter : node.parameters.getNodes()) {
            BoundTypeNode type = bindType(parameter.getType());
            BoundNameExpressionNode name = new BoundNameExpressionNode(parameter.getName(), new ForwardSymbolRef(), type.type);

            boolean duplicate = false;
            for (BoundParameterNode boundParameterNode : parameters) {
                if (name.value.isEmpty() || boundParameterNode.getName().value.isEmpty()) {
                    continue;
                }
                if (name.value.equals(boundParameterNode.getName().value)) {
                    duplicate = true;
                    break;
                }
            }

            if (duplicate) {
                addDiagnostic(BinderErrors.SymbolAlreadyDeclared, name, name.value);
            } else {
                parameters.add(new BoundParameterNode(parameter, name, type));
            }
        }
        return new BoundParameterListNode(node, parameters);
    }

    private BoundStatementsListNode bindStatementList(StatementsListNode node) {
        List<BoundStatementNode> statements = node.statements.stream().map(this::bindStatement).toList();
        return new BoundStatementsListNode(node, statements, context.getLifted());
    }

    private BoundStatementNode bindStatement(StatementNode statement) {
        return switch (statement.getNodeType()) {
            case ASSIGNMENT_STATEMENT -> bindAssignmentStatement((AssignmentStatementNode) statement);
            case BLOCK_STATEMENT -> bindBlockStatement((BlockStatementNode) statement);
            case VARIABLE_DECLARATION -> bindVariableDeclaration((VariableDeclarationNode) statement);
            case EXPRESSION_STATEMENT -> bindExpressionStatement((ExpressionStatementNode) statement);
            case IF_STATEMENT -> bindIfStatement((IfStatementNode) statement);
            case RETURN_STATEMENT -> bindReturnStatement((ReturnStatementNode) statement);
            case FOR_LOOP_STATEMENT -> bindForLoopStatement((ForLoopStatementNode) statement);
            case FOREACH_LOOP_STATEMENT -> bindForEachLoopStatement((ForEachLoopStatementNode) statement);
            case WHILE_LOOP_STATEMENT -> bindWhileLoopStatement((WhileLoopStatementNode) statement);
            case BREAK_STATEMENT -> bindBreakStatement((BreakStatementNode) statement);
            case CONTINUE_STATEMENT -> bindContinueStatement((ContinueStatementNode) statement);
            case EMPTY_STATEMENT -> bindEmptyStatement((EmptyStatementNode) statement);
            case INVALID_STATEMENT -> bindInvalidStatement((InvalidStatementNode) statement);
            case INCREMENT_STATEMENT, DECREMENT_STATEMENT -> bindPostfixStatement((PostfixStatementNode) statement);
            case TRY_STATEMENT -> bindTryStatement((TryStatementNode) statement);
            case THROW_STATEMENT -> bindThrowStatement((ThrowStatementNode) statement);
            default -> throw new InternalException();
        };
    }

    private BoundBlockStatementNode bindBlockStatement(BlockStatementNode block) {
        pushScope();
        List<BoundStatementNode> statements = block.statements.stream().map(this::bindStatement).toList();
        popScope();
        return new BoundBlockStatementNode(block, statements);
    }

    private BoundStatementNode bindAssignmentStatement(AssignmentStatementNode statement) {
        BoundExpressionNode left = bindExpression(statement.left);
        BoundAssignmentOperatorNode operatorNode = new BoundAssignmentOperatorNode(statement.operator);
        boolean compound = operatorNode.operator != AssignmentOperator.ASSIGNMENT;
        if (!left.canSet() || compound && !left.type.isInstanceOf(left.getWriteType())) {
            addDiagnostic(BinderErrors.ExpressionCannotBeSet, statement.left);
        }

        if (!compound) {
            BoundExpressionNode right = bindAndConvert(statement.right, left.getWriteType());
            return new BoundAssignmentStatementNode(statement, left, operatorNode, right);
        }

        BinaryOperator operator = operatorNode.operator.getBinaryOperator();
        assert operator != null;
        BoundExpressionNode right;
        BinaryOperationResolveResult result;
        if (operator == BinaryOperator.NULL_COALESCING) {
            // Unlike ??, ??= cannot widen the result to the fallback's type.
            // Both branches are stored back into the same destination.
            SType target = left.getWriteType();
            right = bindExpressionOrThrow(statement.right, target);
            BinaryOperation operation = resolveDirectBinaryOperation(left.type, operator, left.type);
            if (operation != null) {
                return new BoundAugmentedAssignmentStatementNode(
                        statement, left, operatorNode, operation, convert(right, target));
            }
            result = null;
        } else {
            right = bindExpression(statement.right);
            result = resolveBinaryOperation(left.type, operator, right.type, false);
        }

        if (result == null || !canStoreCompoundResult(left.type, result.operation)) {
            if (result == null) {
                addDiagnostic(BinderErrors.BinaryOperatorNotDefined, operatorNode, operator, left.type, right.type);
            } else {
                addDiagnostic(BinderErrors.AugmentedAssignmentInvalidType, operatorNode,
                        operator, left.type, right.type, result.operation.getResultType());
            }
            return new BoundAugmentedAssignmentStatementNode(
                    statement,
                    left,
                    operatorNode,
                    UndefinedBinaryOperation.instance,
                    right);
        }

        if (result.rightCast != null) {
            right = new BoundImplicitCastExpressionNode(right, result.rightCast, right.getRange());
        }

        return new BoundAugmentedAssignmentStatementNode(
                statement,
                left,
                operatorNode,
                result.operation,
                right);
    }

    private boolean canStoreCompoundResult(SType destination, BinaryOperation operation) {
        SType result = operation.getResultType();
        if (destination == SUnknown.instance || result == SUnknown.instance || result.isInstanceOf(destination)) {
            return true;
        }
        if (!(result instanceof SValueType value)) {
            return false;
        }
        // Widening between JVM int operands needs no extra bytecode.
        if (destination instanceof SValueType && value.getStoreInst() == destination.getStoreInst() &&
                SType.implicitCastTo(value, destination) != null) {
            return true;
        }
        // The compiler narrows the int result of built-in int8 and int16 arithmetic on assignment.
        if (operation instanceof SingleInstructionBinaryOperation && result == SInt.instance &&
                (destination == SInt8.instance || destination == SInt16.instance)) {
            return true;
        }
        return value.getBoxed() == SBoxedType.of(destination);
    }

    private BoundVariableDeclarationNode bindVariableDeclaration(VariableDeclarationNode variableDeclaration) {
        BoundTypeNode variableType;
        BoundExpressionNode expression;

        if (variableDeclaration.type.is(ParserNodeType.LET_TYPE)) {
            if (variableDeclaration.expression != null) {
                expression = bindExpression(variableDeclaration.expression);
                if (expression.type instanceof SMethodGroup) {
                    expression = inferFunctionReference(expression, variableDeclaration.type);
                }
                if (expression.type instanceof SUnconvertedLambda) {
                    addDiagnostic(BinderErrors.LetUnboundLambda, variableDeclaration.type);
                }
                if (expression.getNodeType() == BoundNodeType.EMPTY_COLLECTION_EXPRESSION) {
                    addDiagnostic(BinderErrors.LetEmptyCollection, variableDeclaration.type);
                }
                if (expression.type == SNull.instance) {
                    addDiagnostic(BinderErrors.LetNull, variableDeclaration.type);
                }
                if (expression.type == SVoidType.instance) {
                    addDiagnostic(BinderErrors.VoidInitializer, expression);
                    expression = new BoundInvalidExpressionNode(List.of(expression), expression.getRange());
                }
            } else {
                TextRange range = variableDeclaration.name.getRange();
                expression = new BoundInvalidExpressionNode(List.of(), new SingleLineTextRange(range.getLine1(), range.getColumn1(), range.getPosition(), 0));
            }
            variableType = new BoundLetTypeNode((LetTypeNode) variableDeclaration.type, expression.type.getInferredType());
        } else {
            variableType = bindType(variableDeclaration.type);
            if (variableDeclaration.expression != null) {
                expression = bindAndConvert(variableDeclaration.expression, variableType.type);
            } else {
                if (variableType.type != SUnknown.instance && !variableType.type.hasDefaultValue()) {
                    addDiagnostic(BinderErrors.NoDefaultValue, variableDeclaration, variableType.type);
                }
                expression = null;
            }
        }

        boolean exists = context.hasLocalSymbol(variableDeclaration.name.value);
        SymbolRef symbolRef;
        if (exists) {
            symbolRef = new InvalidSymbolRef();
            addDiagnostic(
                    BinderErrors.SymbolAlreadyDeclared,
                    variableDeclaration.name,
                    variableDeclaration.name.value);
        } else {
            TextRange definition = TextRange.combine(
                    variableDeclaration.keyword,
                    variableDeclaration.colon == null ? variableDeclaration.name : variableDeclaration.type);
            LocalVariable variable = new LocalVariable(variableDeclaration.name.value, variableType.type, definition);
            symbolRef = new MutableSymbolRef(variable);
            context.addLocalVariable(symbolRef);
        }

        BoundNameExpressionNode name = new BoundNameExpressionNode(variableDeclaration.name, symbolRef, variableType.type);

        return new BoundVariableDeclarationNode(variableDeclaration, variableType, name, expression);
    }

    private BoundExpressionNode inferFunctionReference(BoundExpressionNode expression, Locatable let) {
        if (expression instanceof BoundParenthesizedExpressionNode parenthesized) {
            return new BoundParenthesizedExpressionNode(
                    parenthesized.syntaxNode,
                    inferFunctionReference(parenthesized.inner, let));
        }

        ConversionInfo conversion;
        SType returnType;
        List<SType> parameterTypes;
        if (expression instanceof BoundMethodGroupExpressionNode group) {
            if (group.candidates.size() != 1) {
                addDiagnostic(BinderErrors.LetOverloadedReference, let, group.method.name);
                return new BoundInvalidExpressionNode(List.of(group), group.getRange());
            }
            MethodReference method = group.candidates.getFirst();
            conversion = new ConversionInfo(ConversionType.METHOD_GROUP_TO_GENERIC, method);
            returnType = method.getReturn();
            parameterTypes = method.getParameterTypes();
        } else if (expression instanceof BoundFunctionGroupExpressionNode group) {
            if (group.candidates.size() != 1) {
                addDiagnostic(BinderErrors.LetOverloadedReference, let, group.syntaxNode.value);
                return new BoundInvalidExpressionNode(List.of(group), group.getRange());
            }
            Function function = group.candidates.getFirst();
            conversion = new ConversionInfo(ConversionType.FUNCTION_TO_GENERIC, function);
            returnType = function.getFunctionType().getReturnType();
            parameterTypes = function.getParameterTypes();
        } else {
            return expression;
        }

        SGenericFunction type = context.getGenericFunction(returnType, parameterTypes.toArray(SType[]::new));
        return convert(conversion, expression, type);
    }

    private BoundExpressionStatementNode bindExpressionStatement(ExpressionStatementNode statement) {
        return new BoundExpressionStatementNode(statement, bindExpression(statement.expression));
    }

    private BoundIfStatementNode bindIfStatement(IfStatementNode statement) {
        ConditionFlow flow = bindExpressionAsConditionFlow(statement.condition);
        BoundExpressionNode condition = convert(flow.expression(), SBoolean.instance);

        pushScope();
        addVariablesToContext(flow.whenTrueLocals());
        BoundStatementNode thenStatement = bindStatement(statement.thenStatement);
        popScope();

        pushScope();
        addVariablesToContext(flow.whenFalseLocals());
        BoundStatementNode elseStatement = statement.elseStatement == null ? null : bindStatement(statement.elseStatement);
        popScope();

        boolean thenTerminates = new ControlFlowAnalyzer().analyzeStatement(thenStatement) == FlowResult.TERMINATES;
        boolean elseTerminates = elseStatement != null && new ControlFlowAnalyzer().analyzeStatement(elseStatement) == FlowResult.TERMINATES;

        List<SymbolRef> fallthroughLocals = List.of();
        if (thenTerminates && !elseTerminates && !flow.whenFalseLocals().isEmpty()) {
            fallthroughLocals = flow.whenFalseLocals();
        }
        if (!thenTerminates && elseTerminates && !flow.whenTrueLocals().isEmpty()) {
            fallthroughLocals = flow.whenTrueLocals();
        }

        if (statement.elseStatement == null && !thenTerminates) {
            reportUnscopedPatterns(flow.whenFalseLocals());
        }
        addVariablesToContext(fallthroughLocals);

        return new BoundIfStatementNode(statement, condition, thenStatement, elseStatement, new FallthroughFlow(flow, fallthroughLocals));
    }

    private BoundReturnStatementNode bindReturnStatement(ReturnStatementNode statement) {
        if (statement.expression == null) {
            if (context.getReturnType() == SVoidType.instance) {
                return new BoundReturnStatementNode(statement, null);
            } else {
                addDiagnostic(
                        BinderErrors.EmptyReturnStatement,
                        statement);
                return new BoundReturnStatementNode(statement, new BoundInvalidExpressionNode(List.of(), statement.getRange().subRange(6)));
            }
        } else {
            SType expected = context.getReturnType();
            BoundExpressionNode expression = bindExpression(statement.expression, expected);
            return new BoundReturnStatementNode(statement, convertReturn(expression, expected));
        }
    }

    private BoundForLoopStatementNode bindForLoopStatement(ForLoopStatementNode statement) {
        pushScope(new LoopFrame(context.getFrame(), new Label(), new Label()));
        BoundStatementNode init = statement.init != null ? bindStatement(statement.init) : null;

        BoundExpressionNode condition;
        if (statement.condition != null) {
            condition = convert(bindExpression(statement.condition), SBoolean.instance);
            if (condition.type != SBoolean.instance) {
                addDiagnostic(BinderErrors.CannotImplicitlyConvert, condition, condition.type.toString(), SBoolean.instance.toString());
            }
        } else {
            condition = null;
        }

        BoundStatementNode update = statement.update != null ? bindStatement(statement.update) : null;
        BoundStatementNode body = bindStatement(statement.body);

        popScope();

        return new BoundForLoopStatementNode(statement, init, condition, update, body);
    }

    private BoundForEachLoopStatementNode bindForEachLoopStatement(ForEachLoopStatementNode statement) {
        pushScope(new LoopFrame(context.getFrame(), new Label(), new Label()));

        SymbolRef index = context.addLocalVariable(null, SInt.instance, null);
        SymbolRef length = context.addLocalVariable(null, SInt.instance, null);

        BoundTypeNode variableType;

        BoundExpressionNode iterable = bindExpression(statement.iterable);
        if (iterable.type instanceof SArrayType arrayType) {
            if (statement.typeNode.is(ParserNodeType.LET_TYPE)) {
                variableType = new BoundLetTypeNode((LetTypeNode) statement.typeNode, arrayType.getElementsType().getInferredType());
            } else {
                variableType = bindType(statement.typeNode);
                // TODO: foreach still requires an exact element type. Iterating
                // Integer[] with an int variable would need an unbox on each load.
                if (!arrayType.getElementsType().equals(variableType.type)) {
                    addDiagnostic(BinderErrors.ForEachTypesNotMatch, statement.typeNode);
                }
            }
        } else {
            addDiagnostic(BinderErrors.CannotIterate, iterable, iterable.type.toString());

            if (statement.typeNode.is(ParserNodeType.LET_TYPE)) {
                variableType = new BoundLetTypeNode((LetTypeNode) statement.typeNode, SUnknown.instance);
            } else {
                variableType = bindType(statement.typeNode);
            }
        }

        boolean exists = context.hasLocalSymbol(statement.name.value);
        BoundNameExpressionNode name;
        if (exists) {
            name = new BoundNameExpressionNode(statement.name, new InvalidSymbolRef(), variableType.type);
            addDiagnostic(
                    BinderErrors.SymbolAlreadyDeclared,
                    statement.name,
                    statement.name.value);
        } else {
            TextRange definition = TextRange.combine(statement.let, statement.colon == null ? statement.name : statement.typeNode);
            SymbolRef symbolRef = context.addLocalVariable(statement.name.value, variableType.type, definition);
            name = new BoundNameExpressionNode(statement.name, symbolRef);
        }

        BoundStatementNode body = bindStatement(statement.body);

        popScope();

        return new BoundForEachLoopStatementNode(
                statement,
                variableType, name, iterable, body,
                index, length);
    }

    private BoundWhileLoopStatementNode bindWhileLoopStatement(WhileLoopStatementNode statement) {
        pushScope(new LoopFrame(context.getFrame(), new Label(), new Label()));

        BoundExpressionNode condition = convert(bindExpression(statement.condition), SBoolean.instance);
        if (condition.type != SBoolean.instance) {
            addDiagnostic(BinderErrors.CannotImplicitlyConvert, condition, condition.type.toString(), SBoolean.instance.toString());
        }

        BoundStatementNode body = bindStatement(statement.body);

        popScope();

        return new BoundWhileLoopStatementNode(condition, body, statement);
    }

    private BoundBreakStatementNode bindBreakStatement(BreakStatementNode statement) {
        boolean isInsideLoop = context.getFrame().getClosestLoop() != null;
        if (!isInsideLoop) {
            addDiagnostic(BinderErrors.NoLoop, statement);
        }
        return new BoundBreakStatementNode(statement, isInsideLoop);
    }

    private BoundContinueStatementNode bindContinueStatement(ContinueStatementNode statement) {
        boolean isInsideLoop = context.getFrame().getClosestLoop() != null;
        if (!isInsideLoop) {
            addDiagnostic(BinderErrors.NoLoop, statement);
        }
        return new BoundContinueStatementNode(statement, isInsideLoop);
    }

    private BoundEmptyStatementNode bindEmptyStatement(EmptyStatementNode statement) {
        return new BoundEmptyStatementNode(statement);
    }

    private BoundInvalidStatementNode bindInvalidStatement(InvalidStatementNode statement) {
        return new BoundInvalidStatementNode(statement);
    }

    private BoundPostfixStatementNode bindPostfixStatement(PostfixStatementNode statement) {
        BoundExpressionNode expression = bindExpression(statement.expression);
        if (!expression.canSet() || !expression.type.isInstanceOf(expression.getWriteType())) {
            addDiagnostic(BinderErrors.ExpressionCannotBeSet, expression);
        }

        boolean isInc = statement.is(ParserNodeType.INCREMENT_STATEMENT);

        SType type = expression.type;
        PostfixOperation operation = isInc ? type.increment() : type.decrement();
        if (operation == null) {
            operation = UndefinedPostfixOperation.INSTANCE;
            addDiagnostic(
                    BinderErrors.CannotApplyIncDec,
                    statement,
                    isInc ? "++" : "--",
                    type.toString());
        }

        return new BoundPostfixStatementNode(
                statement,
                isInc ? BoundNodeType.INCREMENT_STATEMENT : BoundNodeType.DECREMENT_STATEMENT,
                expression,
                operation);
    }

    private BoundTryStatementNode bindTryStatement(TryStatementNode statement) {
        BoundBlockStatementNode block = bindBlockStatement(statement.block);

        BoundBlockStatementNode catchBlock = null;
        BoundSymbolNode exceptionSymbol = null;
        if (statement.catchClause != null) {
            pushScope();
            if (statement.catchClause.declaration != null) {
                String name = statement.catchClause.declaration.identifier.value;
                boolean exists = context.hasLocalSymbol(name);
                SymbolRef symbolRef;
                if (exists) {
                    symbolRef = new InvalidSymbolRef();
                    addDiagnostic(
                            BinderErrors.SymbolAlreadyDeclared,
                            statement.catchClause.declaration.identifier,
                            name);
                } else {
                    LocalVariable variable = new LocalVariable(name, SType.fromJavaType(Throwable.class), statement.catchClause.declaration.identifier.getRange());
                    symbolRef = new MutableSymbolRef(variable);
                    context.addLocalVariable(symbolRef);
                }

                exceptionSymbol = new BoundSymbolNode(statement.catchClause.declaration.identifier, symbolRef);
            }

            pushScope(new TryCatchFrame(context.getFrame(), new LocalVariable(SType.fromJavaType(Throwable.class))));
            catchBlock = bindBlockStatement(statement.catchClause.block);
            popScope();

            popScope();
        }

        BoundBlockStatementNode finallyBlock = null;
        if (statement.finallyClause != null) {
            finallyBlock = bindBlockStatement(statement.finallyClause.block);
        }

        return new BoundTryStatementNode(
                statement,
                block,
                exceptionSymbol,
                catchBlock,
                finallyBlock);
    }

    private BoundThrowStatementNode bindThrowStatement(ThrowStatementNode statement) {
        if (statement.expression != null) {
            BoundExpressionNode expression = bindExpression(statement.expression);
            SType throwable = SType.fromJavaType(Throwable.class);
            if (!expression.type.isInstanceOf(throwable)) {
                addDiagnostic(BinderErrors.ThrowInvalidType, expression, throwable, expression.type);
            }

            return new BoundThrowStatementNode(statement, expression);
        } else {
            TryCatchFrame tryCatchFrame = context.getFrame().getClosestTryCatch();
            if (tryCatchFrame == null) {
                addDiagnostic(BinderErrors.RethrowNotAllowed, statement);
            }

            return new BoundThrowStatementNode(statement, null);
        }
    }

    private BoundExpressionNode bindAndConvert(ExpressionNode expression, SType expected) {
        return convert(bindExpression(expression, expected), expected);
    }

    private BoundExpressionNode bindExpression(ExpressionNode expression) {
        return bindExpression(expression, null);
    }

    private BoundExpressionNode bindExpression(ExpressionNode expression, @Nullable SType expected) {
        return bindExpression(expression, false, expected);
    }

    private BoundExpressionNode bindExpression(ExpressionNode expression, boolean invocationContext, @Nullable SType expected) {
        BoundExpressionNode result = bindExpressionAll(expression, invocationContext, expected);

        if (result.is(BoundNodeType.STATIC_REFERENCE)) {
            addDiagnostic(BinderErrors.TypeReferenceNotAllowed, expression, expression.getRange().extract(code));
            return new BoundInvalidExpressionNode(List.of(result), List.of(), expression.getRange());
        }

        if (result.is(BoundNodeType.THROW_EXPRESSION)) {
            addDiagnostic(BinderErrors.ThrowExpressionNotAllowed, expression, expression.getRange().extract(code));
            return new BoundInvalidExpressionNode(List.of(result), List.of(), expression.getRange());
        }

        return result;
    }

    private BoundExpressionNode bindExpressionOrStaticRef(ExpressionNode expression) {
        BoundExpressionNode result = bindExpressionAll(expression, false, null);

        if (result.is(BoundNodeType.THROW_EXPRESSION)) {
            addDiagnostic(BinderErrors.ThrowExpressionNotAllowed, expression, expression.getRange().extract(code));
            return new BoundInvalidExpressionNode(List.of(result), List.of(), expression.getRange());
        }

        return result;
    }

    private BoundExpressionNode bindExpressionOrThrow(ExpressionNode expression, @Nullable SType expected) {
        BoundExpressionNode result = bindExpressionAll(expression, false, expected);

        if (result.is(BoundNodeType.STATIC_REFERENCE)) {
            addDiagnostic(BinderErrors.TypeReferenceNotAllowed, expression, expression.getRange().extract(code));
            return new BoundInvalidExpressionNode(List.of(result), List.of(), expression.getRange());
        }

        return result;
    }

    private BoundExpressionNode bindExpressionAll(ExpressionNode expression, boolean invocationContext, @Nullable SType expected) {
        return switch (expression.getNodeType()) {
            case NULL_EXPRESSION -> bindNullExpression((NullExpressionNode) expression);
            case BOOLEAN_LITERAL -> bindBooleanLiteralExpression((BooleanLiteralExpressionNode) expression);
            case INTEGER_LITERAL -> bindIntegerLiteralExpression((IntegerLiteralExpressionNode) expression);
            case INTEGER64_LITERAL -> bindInteger64LiteralExpression((Integer64LiteralExpressionNode) expression);
            case FLOAT_LITERAL -> bindFloatLiteralExpression((FloatLiteralExpressionNode) expression);
            case STRING_LITERAL -> bindStringLiteralExpression((StringLiteralExpressionNode) expression);
            case CHAR_LITERAL -> bindCharLiteralExpression((CharLiteralExpressionNode) expression);
            case PARENTHESIZED_EXPRESSION -> bindParenthesizedExpression((ParenthesizedExpressionNode) expression, expected);
            case UNARY_EXPRESSION -> bindUnaryExpression((UnaryExpressionNode) expression);
            case BINARY_EXPRESSION -> bindBinaryExpression((BinaryExpressionNode) expression, expected);
            case IS_EXPRESSION -> bindIsExpression((IsExpressionNode) expression);
            case TYPE_CAST_EXPRESSION -> bindTypeCastExpression((TypeCastExpressionNode) expression);
            case CONDITIONAL_EXPRESSION -> bindConditionalExpression((ConditionalExpressionNode) expression, expected, false);
            case INDEX_EXPRESSION -> bindIndexExpression((IndexExpressionNode) expression);
            case INVOCATION_EXPRESSION -> bindInvocationExpression((InvocationExpressionNode) expression, expected);
            case NAME_EXPRESSION -> bindNameExpression((NameExpressionNode) expression, invocationContext);
            case THIS_EXPRESSION -> bindThisExpression((ThisExpressionNode) expression);
            case BASE_EXPRESSION -> bindBaseExpression((BaseExpressionNode) expression);
            case STATIC_REFERENCE -> bindStaticReferenceExpression((StaticReferenceNode) expression);
            case MEMBER_ACCESS_EXPRESSION -> bindMemberAccessExpression((MemberAccessExpressionNode) expression, invocationContext);
            case REF_ARGUMENT_EXPRESSION -> bindRefArgumentExpression((RefArgumentExpressionNode) expression);
            case ARRAY_CREATION_EXPRESSION -> bindArrayCreationExpression((ArrayCreationExpressionNode) expression);
            case ARRAY_INITIALIZER_EXPRESSION -> bindArrayInitializerExpression((ArrayInitializerExpressionNode) expression);
            case OBJECT_CREATION_EXPRESSION -> bindObjectCreationExpressionNode((ObjectCreationExpressionNode) expression, expected);
            case COLLECTION_EXPRESSION -> bindCollectionExpression((CollectionExpressionNode) expression, expected);
            case LAMBDA_EXPRESSION -> bindLambdaExpression((LambdaExpressionNode) expression);
            case AWAIT_EXPRESSION -> bindAwaitExpression((AwaitExpressionNode) expression);
            case META_INVALID_EXPRESSION -> bindInvalidMetaExpression((InvalidMetaExpressionNode) expression);
            case META_CAST_EXPRESSION -> bindMetaCastExpression((MetaCastExpressionNode) expression);
            case META_TYPE_EXPRESSION -> bindMetaTypeExpression((MetaTypeExpressionNode) expression);
            case META_TYPE_OF_EXPRESSION -> bindMetaTypeOfExpression((MetaTypeOfExpressionNode) expression);
            case THROW_EXPRESSION -> bindThrowExpression((ThrowExpressionNode) expression);
            case INVALID_EXPRESSION -> bindInvalidExpression((InvalidExpressionNode) expression);
            default -> throw new InternalException();
        };
    }

    private ConditionFlow bindExpressionAsConditionFlow(ExpressionNode expression) {
        return switch (expression.getNodeType()) {
            case PARENTHESIZED_EXPRESSION -> bindParenthesizedExpressionAsCondition((ParenthesizedExpressionNode) expression);
            case IS_EXPRESSION -> bindIsExpressionAsCondition((IsExpressionNode) expression);
            case UNARY_EXPRESSION -> bindUnaryExpressionAsCondition((UnaryExpressionNode) expression);
            case BINARY_EXPRESSION -> bindBinaryExpressionAsCondition((BinaryExpressionNode) expression);
            default -> new ConditionFlow(bindExpression(expression));
        };
    }

    private BoundParenthesizedExpressionNode bindParenthesizedExpression(ParenthesizedExpressionNode parenthesizedExpression, @Nullable SType expected) {
        return new BoundParenthesizedExpressionNode(parenthesizedExpression, bindExpression(parenthesizedExpression.inner, expected));
    }

    private BoundExpressionNode bindUnaryExpression(UnaryExpressionNode unary) {
        if (unary.operand.is(ParserNodeType.INTEGER_LITERAL)) {
            IntegerLiteralExpressionNode literal = (IntegerLiteralExpressionNode) unary.operand;
            return bindIntegerLiteralExpression(literal.withSign(unary.operator));
        }
        if (unary.operand.is(ParserNodeType.INTEGER64_LITERAL)) {
            Integer64LiteralExpressionNode literal = (Integer64LiteralExpressionNode) unary.operand;
            return bindInteger64LiteralExpression(literal.withSign(unary.operator));
        }

        return bindUnaryExpression(unary, bindExpression(unary.operand));
    }

    private BoundUnaryExpressionNode bindUnaryExpression(UnaryExpressionNode unary, BoundExpressionNode operand) {
        UnaryOperation operation = resolveUnaryOperation(unary.operator.operator, operand.type);
        BoundUnaryOperatorNode operator;
        if (operation != null) {
            operator = new BoundUnaryOperatorNode(unary.operator, operation);
        } else {
            addDiagnostic(
                    BinderErrors.UnaryOperatorNotDefined,
                    unary,
                    unary.operator.operator.toString(),
                    operand.type.toString());
            operator = new BoundUnaryOperatorNode(unary.operator, UndefinedUnaryOperation.instance);
        }
        return new BoundUnaryExpressionNode(unary, operator, operand);
    }

    private BoundExpressionNode bindBinaryExpression(BinaryExpressionNode binary, @Nullable SType expected) {
        if (binary.operator.token.is(TokenType.IN)) {
            return bindInExpression(binary);
        }

        if (binary.operator.operator == BinaryOperator.NULL_COALESCING) {
            BoundExpressionNode left = bindExpression(binary.left, expected);
            SType target = coalescingFallbackTarget(left, binary.right, expected);
            BoundExpressionNode right = bindExpressionOrThrow(binary.right, target);
            // Sibling implementations can share a declared interface even
            // though neither is assignable to the other.
            if (expected instanceof SReferenceType && !expected.isSyntheticType() &&
                    left.type.isInstanceOf(expected) && right.type.isInstanceOf(expected) &&
                    !left.type.isInstanceOf(right.type) && !right.type.isInstanceOf(left.type)) {
                BinaryOperation operation = resolveDirectBinaryOperation(expected, BinaryOperator.NULL_COALESCING, expected);
                if (operation != null) {
                    return new BoundBinaryExpressionNode(binary, left, new BoundBinaryOperatorNode(binary.operator, operation), right);
                }
            }
            return bindBinaryExpression(binary, left, right);
        }

        return bindBinaryExpression(binary, bindExpression(binary.left), bindExpression(binary.right));
    }

    private @Nullable SType coalescingFallbackTarget(
            BoundExpressionNode left, ExpressionNode fallback, @Nullable SType expected
    ) {
        // A parameter can provide a wider target than the left operand,
        // e.g. List<String> for an ArrayList<String> and a new LinkedList<>().
        if (expected == SUnknown.instance) {
            targetDependentReturn = true;
        }
        if (!(left.type instanceof SReferenceType) || left.type.isSyntheticType() || inferenceResult(left, true) != null ||
                !anyResult(fallback, Binder::canUseTarget)) {
            return expected;
        }
        boolean arrayLiteral = left.type instanceof SArrayType && anyResult(fallback, CollectionExpressionNode.class::isInstance);
        boolean hasTarget = expected != null && !expected.isSyntheticType();
        // A destination such as Object cannot supply the component of [].
        if (hasTarget && (!arrayLiteral || expected.getInputType() instanceof SArrayType || !left.type.isInstanceOf(expected))) {
            return expected;
        }
        // Keep an already applicable fallback's natural return type. Forcing
        // <T> T to the left type can introduce an invalid JVM checkcast.
        var trial = tryArgument(fallback, SUnknown.instance);
        SType natural = trial.expression.type;
        if (trial.failed || arrayLiteral && natural.isInstanceOf(left.type)) {
            return left.type;
        }
        if (hasTarget && natural.isInstanceOf(expected)) {
            return expected;
        }
        return resolveBinaryOperation(left.type, BinaryOperator.NULL_COALESCING, natural, true) == null ? left.type : expected;
    }

    private BoundBinaryExpressionNode bindBinaryExpression(BinaryExpressionNode binary, BoundExpressionNode left, BoundExpressionNode right) {
        BinaryOperationResolveResult result = resolveBinaryOperation(left.type, binary.operator.operator, right.type, true);
        if (result == null) {
            addDiagnostic(
                    BinderErrors.BinaryOperatorNotDefined,
                    binary,
                    binary.operator.operator.toString(),
                    left.type.toString(),
                    right.type.toString());
            BoundBinaryOperatorNode operator = new BoundBinaryOperatorNode(binary.operator, UndefinedBinaryOperation.instance);
            return new BoundBinaryExpressionNode(binary, left, operator, right);
        }

        if (result.leftCast != null) {
            left = new BoundImplicitCastExpressionNode(left, result.leftCast, left.getRange());
        }
        if (result.rightCast != null) {
            right = new BoundImplicitCastExpressionNode(right, result.rightCast, right.getRange());
        }

        BoundBinaryOperatorNode operator = new BoundBinaryOperatorNode(binary.operator, result.operation);
        return new BoundBinaryExpressionNode(binary, left, operator, right);
    }

    private BoundExpressionNode bindIsExpression(IsExpressionNode is) {
        // An ordinary expression consumes the boolean without introducing a scope.
        ConditionFlow flow = bindIsExpressionAsCondition(is);
        reportUnscopedPatterns(flow.allLocals());
        return flow.expression();
    }

    private void reportUnscopedPatterns(List<SymbolRef> locals) {
        for (SymbolRef ref : locals) {
            Symbol variable = ref.get();
            diagnostics.add(new DiagnosticMessage(
                    BinderErrors.PatternVariableWithoutScope, variable.getDefinition(), variable.getName()));
        }
    }

    private ConditionFlow bindParenthesizedExpressionAsCondition(ParenthesizedExpressionNode parenthesized) {
        ConditionFlow flow = bindExpressionAsConditionFlow(parenthesized.inner);
        return new ConditionFlow(
                new BoundParenthesizedExpressionNode(parenthesized, flow.expression()),
                flow.whenTrueLocals(),
                flow.whenFalseLocals(),
                flow.allLocals());
    }

    private BoundExpressionNode bindRuntimeOperand(ExpressionNode node, ErrorCode voidError) {
        BoundExpressionNode expression = bindExpression(node);
        if (expression.type == SVoidType.instance) {
            addDiagnostic(voidError, expression);
        } else if (expression.type instanceof SMethodGroup || expression.type instanceof SUnconvertedLambda ||
                expression.type == SEmptyCollection.instance) {
            // A runtime check cannot supply the target type needed to create the value.
            addDiagnostic(BinderErrors.RuntimeOperandNeedsType, expression);
        }
        return expression;
    }

    private ConditionFlow bindIsExpressionAsCondition(IsExpressionNode is) {
        BoundExpressionNode expression = bindRuntimeOperand(is.expression, BinderErrors.VoidPatternInput);
        PatternFlow flow = bindPattern(is.pattern);
        return new ConditionFlow(
                new BoundIsExpressionNode(is, expression, flow.pattern),
                flow.whenTrueLocals,
                flow.whenFalseLocals,
                Stream.concat(flow.whenTrueLocals.stream(), flow.whenFalseLocals.stream()).toList());
    }

    private ConditionFlow bindUnaryExpressionAsCondition(UnaryExpressionNode unary) {
        if (unary.operator.operator != UnaryOperator.NOT) {
            return new ConditionFlow(bindUnaryExpression(unary));
        }

        ConditionFlow inner = bindExpressionAsConditionFlow(unary.operand);
        return new ConditionFlow(
                bindUnaryExpression(unary, inner.expression()),
                inner.whenFalseLocals(),
                inner.whenTrueLocals(),
                inner.allLocals());
    }

    private ConditionFlow bindBinaryExpressionAsCondition(BinaryExpressionNode binary) {
        BiFunction<List<SymbolRef>, List<SymbolRef>, List<SymbolRef>> merge = (list1, list2) -> {
            if (list2.isEmpty()) {
                return list1;
            }
            if (list1.isEmpty()) {
                return list2;
            }

            List<SymbolRef> result = new ArrayList<>(list1);
            for (SymbolRef ref : list2) {
                if (result.stream().anyMatch(r -> r.get().getName().equals(ref.get().getName()))) {
                    addDiagnostic(
                            BinderErrors.VariableRedeclarationInCondition,
                            binary,
                            ref.get().getName());
                } else {
                    result.add(ref);
                }
            }
            return result;
        };

        BinaryOperator operator = binary.operator.operator;
        if (operator != BinaryOperator.BOOLEAN_AND && operator != BinaryOperator.BOOLEAN_OR) {
            return new ConditionFlow(bindBinaryExpression(binary, null));
        }

        ConditionFlow left = bindExpressionAsConditionFlow(binary.left);
        ConditionFlow right = bindExpressionAsConditionFlow(binary.right);
        // Either operand can make && false or || true. Declarations
        // depending on that outcome cannot reach an enclosing scope.
        List<SymbolRef> whenTrueLocals;
        List<SymbolRef> whenFalseLocals;
        if (operator == BinaryOperator.BOOLEAN_AND) {
            reportUnscopedPatterns(left.whenFalseLocals());
            reportUnscopedPatterns(right.whenFalseLocals());
            whenTrueLocals = merge.apply(left.whenTrueLocals(), right.whenTrueLocals());
            whenFalseLocals = List.of();
        } else {
            reportUnscopedPatterns(left.whenTrueLocals());
            reportUnscopedPatterns(right.whenTrueLocals());
            whenTrueLocals = List.of();
            whenFalseLocals = merge.apply(left.whenFalseLocals(), right.whenFalseLocals());
        }

        return new ConditionFlow(
                bindBinaryExpression(binary, left.expression(), right.expression()),
                whenTrueLocals,
                whenFalseLocals,
                Stream.concat(left.allLocals().stream(), right.allLocals().stream()).toList());
    }

    private PatternFlow bindPattern(PatternNode pattern) {
        return switch (pattern.getNodeType()) {
            case NOT_PATTERN -> {
                NotPatternNode notPatternNode = (NotPatternNode) pattern;
                PatternFlow inner = bindPattern(notPatternNode.inner);
                yield new PatternFlow(
                        new BoundNotPattern(notPatternNode, inner.pattern, notPatternNode.getRange()),
                        inner.whenFalseLocals,
                        inner.whenTrueLocals);
            }
            case CONSTANT_PATTERN -> {
                ConstantPatternNode constantPatternNode = (ConstantPatternNode) pattern;
                BoundExpressionNode expression = bindExpression(constantPatternNode.expression);
                if (!isConstant(expression)) {
                    addDiagnostic(BinderErrors.ConstantExpressionExpected, expression);
                }
                yield new PatternFlow(
                        new BoundConstantPatternNode(constantPatternNode, expression, constantPatternNode.getRange()));
            }
            case TYPE_PATTERN -> {
                TypePatternNode typePatternNode = (TypePatternNode) pattern;
                BoundTypeNode typeNode = bindRuntimeType(typePatternNode.typeNode);
                yield new PatternFlow(
                        new BoundTypePatternNode(typePatternNode, typeNode, typePatternNode.getRange()));
            }
            case DECLARATION_PATTERN -> {
                DeclarationPatternNode declarationPatternNode = (DeclarationPatternNode) pattern;
                BoundTypeNode typeNode = bindRuntimeType(declarationPatternNode.typeNode);
                String name = declarationPatternNode.identifier.value;

                SymbolRef symbolRef;
                List<SymbolRef> whenTrueLocals;
                if (context.hasLocalSymbol(name)) {
                    symbolRef = new InvalidSymbolRef();
                    whenTrueLocals = List.of();
                    addDiagnostic(
                            BinderErrors.SymbolAlreadyDeclared,
                            declarationPatternNode.identifier,
                            name);
                } else {
                    LocalVariable variable = new LocalVariable(name, typeNode.type, declarationPatternNode.identifier.getRange());
                    symbolRef = new MutableSymbolRef(variable);
                    whenTrueLocals = List.of(symbolRef);
                }

                BoundSymbolNode symbolNode = new BoundSymbolNode(declarationPatternNode.identifier, symbolRef);
                yield new PatternFlow(
                        new BoundDeclarationPatternNode(declarationPatternNode, typeNode, symbolNode, declarationPatternNode.getRange()),
                        whenTrueLocals,
                        List.of());
            }
            default -> throw new InternalException();
        };
    }

    private boolean isConstant(BoundExpressionNode expression) {
        return switch (expression.getNodeType()) {
            case NULL_EXPRESSION, BOOLEAN_LITERAL, CHAR_LITERAL, INTEGER_LITERAL, INTEGER64_LITERAL, FLOAT_LITERAL, STRING_LITERAL -> true;
            default -> false;
        };
    }

    private BoundTypeCastExpressionNode bindTypeCastExpression(TypeCastExpressionNode test) {
        BoundExpressionNode expression = bindRuntimeOperand(test.expression, BinderErrors.VoidCastInput);
        BoundTypeNode type = bindRuntimeType(test.type);
        return new BoundTypeCastExpressionNode(test, expression, type);
    }

    private BoundExpressionNode bindInExpression(BinaryExpressionNode binary) {
        BoundExpressionNode left = bindExpression(binary.left);
        BoundExpressionNode right = bindExpression(binary.right);

        if (left.type == SUnknown.instance || right.type == SUnknown.instance) {
            return new BoundInExpressionNode(binary, left, right, UnknownMethodReference.instance);
        }

        List<MethodReference> methods = getInstanceMethodsWithExtensions(right.type.capture(), BoundCallTarget.AccessStrategy.DIRECT);
        for (MethodReference method : methods) {
            if (!method.getName().equals("contains")) {
                continue;
            }
            if (method.getReturn() != SBoolean.instance) {
                continue;
            }
            List<SType> parameters = method.getParameterTypes();
            if (parameters.size() != 1) {
                continue;
            }
            SType parameter = parameters.getFirst();
            if (parameter.equals(left.type)) {
                return new BoundInExpressionNode(binary, left, right, method);
            }
        }

        // TODO: check with casts as second priority

        addDiagnostic(
                BinderErrors.CannotUseInOperator,
                binary,
                right.type.toString(),
                left.type.toString());
        return new BoundInExpressionNode(binary, left, right, UnknownMethodReference.instance);
    }

    private BoundNullExpressionNode bindNullExpression(NullExpressionNode expression) {
        return new BoundNullExpressionNode(expression);
    }

    private BoundBooleanLiteralExpressionNode bindBooleanLiteralExpression(BooleanLiteralExpressionNode bool) {
        return new BoundBooleanLiteralExpressionNode(bool);
    }

    private BoundIntegerLiteralExpressionNode bindIntegerLiteralExpression(IntegerLiteralExpressionNode literal) {
        int value = 0;
        if (literal.value.startsWith("0x")) {
            if (literal.value.length() > 8 + 2) {
                addDiagnostic(BinderErrors.IntegerConstantTooLarge, literal);
                return new BoundIntegerLiteralExpressionNode(literal, 0);
            }
            for (int i = 2; i < literal.value.length(); i++) {
                value = (value << 4) | parseHex(literal.value.charAt(i));
            }
        } else {
            try {
                value = Integer.parseInt(literal.value);
            } catch (NumberFormatException e) {
                ErrorCode code = literal.value.charAt(0) == '-' ? BinderErrors.IntegerConstantTooSmall : BinderErrors.IntegerConstantTooLarge;
                addDiagnostic(code, literal);
            }
        }

        return new BoundIntegerLiteralExpressionNode(literal, value);
    }

    private BoundInteger64LiteralExpressionNode bindInteger64LiteralExpression(Integer64LiteralExpressionNode literal) {
        String str = literal.value.substring(0, literal.value.length() - 1); // remove L

        long value = 0;
        if (str.startsWith("0x")) {
            if (str.length() > 16 + 2) {
                addDiagnostic(BinderErrors.IntegerConstantTooLarge, literal);
                return new BoundInteger64LiteralExpressionNode(literal, 0);
            }
            for (int i = 2; i < str.length(); i++) {
                value = (value << 4) | parseHex(str.charAt(i));
            }
        } else {
            try {
                value = Long.parseLong(str);
            } catch (NumberFormatException e) {
                ErrorCode code = str.charAt(0) == '-' ? BinderErrors.IntegerConstantTooSmall : BinderErrors.IntegerConstantTooLarge;
                addDiagnostic(code, literal);
            }
        }

        return new BoundInteger64LiteralExpressionNode(literal, value);
    }

    private BoundFloatLiteralExpressionNode bindFloatLiteralExpression(FloatLiteralExpressionNode literal) {
        double value;
        try {
            value = Double.parseDouble(literal.value);
        } catch (NumberFormatException e) {
            value = 0;
            addDiagnostic(BinderErrors.InvalidFloatConstant, literal);
        }
        return new BoundFloatLiteralExpressionNode(literal, value);
    }

    private BoundStringLiteralExpressionNode bindStringLiteralExpression(StringLiteralExpressionNode literal) {
        return new BoundStringLiteralExpressionNode(literal, literal.value);
    }

    private BoundCharLiteralExpressionNode bindCharLiteralExpression(CharLiteralExpressionNode literal) {
        return new BoundCharLiteralExpressionNode(literal);
    }

    // Only the argument itself and its conditional branches share an
    // overload's target. A condition or a nested operator binds normally.
    private BoundExpressionNode bindArgumentExpression(ExpressionNode node, @Nullable SType expected, boolean branch) {
        return switch (node) {
            case ParenthesizedExpressionNode group -> new BoundParenthesizedExpressionNode(
                    group, bindArgumentExpression(group.inner, expected, false));
            case ConditionalExpressionNode conditional -> bindConditionalExpression(conditional, expected, true);
            default -> branch ? bindExpressionOrThrow(node, expected) : bindExpression(node, expected);
        };
    }

    private BoundConditionalExpressionNode bindConditionalExpression(
            ConditionalExpressionNode expression, @Nullable SType expected, boolean argument
    ) {
        BoundExpressionNode condition = convert(bindExpression(expression.condition), SBoolean.instance);
        boolean defer = argument && (expected == null || expected == SUnknown.instance);
        BoundExpressionNode whenTrue = defer ? bindArgumentExpression(expression.whenTrue, expected, true) :
                bindExpressionOrThrow(expression.whenTrue, expected);
        BoundExpressionNode whenFalse = defer ? bindArgumentExpression(expression.whenFalse, expected, true) :
                bindExpressionOrThrow(expression.whenFalse, expected);

        if (defer && (whenTrue.type instanceof SMethodGroup || whenFalse.type instanceof SMethodGroup)) {
            // Each candidate must accept both branches. Keep the original
            // references intact until the caller selects one signature.
            return new BoundConditionalExpressionNode(expression, condition, whenTrue, whenFalse, new SMethodGroup(), expression.getRange());
        }
        if (expected != null && !expected.isSyntheticType()) {
            whenTrue = convertMethodReference(whenTrue, expected);
            whenFalse = convertMethodReference(whenFalse, expected);
        }
        ExpressionPair pair = tryCastToCommon(whenTrue, whenFalse, expected);
        if (!pair.result) {
            addDiagnostic(
                    BinderErrors.CannotDetermineConditionalExpressionType,
                    expression,
                    whenTrue.type.toString(), whenFalse.type.toString());
        }

        return new BoundConditionalExpressionNode(expression, condition, pair.expression1, pair.expression2);
    }

    private BoundExpressionNode bindInvocationExpression(InvocationExpressionNode invocation, @Nullable SType expected) {
        BoundTypeArgumentListNode typeArguments = invocation.typeArguments == null ? null :
                new BoundTypeArgumentListNode(invocation.typeArguments,
                        invocation.typeArguments.arguments.getNodes().stream().map(this::bindType).toList());
        if (invocation.callee instanceof MemberAccessExpressionNode memberAccessNode &&
                !memberAccessNode.isStaticAccess() && memberAccessNode.callee.is(ParserNodeType.BASE_EXPRESSION)) {
            return bindBaseMethodCall(invocation, typeArguments, expected);
        }

        // Only a direct call prefers methods. Parentheses in (obj.member)() select the property.
        BoundExpressionNode callee = bindExpression(invocation.callee, true, null);
        if (typeArguments != null && !(callee instanceof BoundMethodGroupExpressionNode) && callee.type != SUnknown.instance) {
            addDiagnostic(BinderErrors.TypeArgumentsNotAllowed, typeArguments);
        }

        if (callee.getNodeType() == BoundNodeType.FUNCTION_GROUP) {
            BoundFunctionGroupExpressionNode functionGroup = (BoundFunctionGroupExpressionNode) callee;
            BindInvocableArgsResult<Function> result = bindInvocableArguments(
                    invocation.arguments,
                    functionGroup.candidates,
                    UnknownFunction.instance);
            if (result.noInvocables) {
                // there should always be candidates
                throw new InternalException();
            } else if (result.noOverload) {
                if (functionGroup.candidates.size() == 1) {
                    // if there is only 1 candidate, bind it, and output more user-friendly error
                    result = new BindInvocableArgsResult<>(
                            functionGroup.candidates.getFirst(),
                            result.argumentsListNode(),
                            false, false, false);
                    addDiagnostic(
                            BinderErrors.FunctionArgumentCountMismatch,
                            functionGroup,
                            functionGroup.syntaxNode.value,
                            result.invocable.getParameters().size(),
                            formatCandidates(functionGroup.candidates));
                } else {
                    addDiagnostic(
                            BinderErrors.NoOverloadedFunctions,
                            functionGroup,
                            functionGroup.syntaxNode.value,
                            invocation.arguments.arguments.size(),
                            formatCandidates(functionGroup.candidates));
                }
            } else if (result.noArgumentConversions) {
                addDiagnostic(
                        BinderErrors.FunctionInvalidArguments,
                        invocation.arguments,
                        functionGroup.syntaxNode.value,
                        formatArgumentTypes(result.argumentsListNode),
                        formatCandidates(functionGroup.candidates));
            }

            BoundFunctionNode functionNode = new BoundFunctionNode(functionGroup.syntaxNode, result.invocable);
            return new BoundFunctionInvocationExpression(
                    invocation,
                    functionNode,
                    result.invocable.getFunctionType().getReturnType(),
                    result.argumentsListNode,
                    result.argumentsListNode.getRefVariables(),
                    invocation.getRange());
        }

        if (callee.getNodeType() == BoundNodeType.METHOD_GROUP) {
            BoundMethodGroupExpressionNode methodGroup = (BoundMethodGroupExpressionNode) callee;
            var result = bindMethodArguments(invocation, typeArguments, methodGroup.candidates, methodGroup.syntaxNode.name, methodGroup.callee.type, expected);
            verifyMethodAccessible(result.invocable, methodGroup.syntaxNode.name, methodGroup.access);

            BoundMethodNode methodNode = new BoundMethodNode(methodGroup.syntaxNode.name, result.invocable);
            return new BoundMethodInvocationExpressionNode(
                    invocation,
                    methodGroup.callee,
                    methodNode,
                    typeArguments,
                    result.argumentsListNode,
                    result.argumentsListNode.getRefVariables(),
                    new BoundCallTarget(
                            result.invocable,
                            BoundCallTarget.DispatchKind.NORMAL,
                            methodGroup.access),
                    invocation.getRange());
        }

        SFunction callableType = callee.type instanceof SClassType clazz ? clazz.getInvocationType() : callee.type.getCallableType();
        if (callableType != null) {
            InvocableObject invocable = new InvocableObject(callableType);
            BindInvocableArgsResult<InvocableObject> result = bindInvocableArguments(
                    invocation.arguments,
                    List.of(invocable));

            if (result.noOverload) {
                addDiagnostic(
                        BinderErrors.CallableArgumentCountMismatch,
                        invocation.arguments,
                        callableType.getParameters().size());
            } else if (result.noArgumentConversions) {
                addDiagnostic(
                        BinderErrors.CallableInvalidArguments,
                        invocation.arguments,
                        formatArgumentTypes(result.argumentsListNode),
                        invocable.toDiagnosticsString());
            }

            return new BoundObjectInvocationExpression(callee, callableType, result.argumentsListNode, invocation.getRange());
        }

        if (callee.type != SUnknown.instance) {
            addDiagnostic(BinderErrors.NotFunction, callee);
        }

        return new BoundInvalidExpressionNode(List.of(callee), List.of(invocation.arguments), invocation.getRange());
    }

    private BindInvocableArgsResult<MethodReference> bindMethodArguments(
            InvocationExpressionNode invocation,
            @Nullable BoundTypeArgumentListNode typeArguments,
            List<MethodReference> methods,
            NameExpressionNode name,
            SType owner,
            @Nullable SType expected
    ) {
        var arguments = bindArguments(invocation.arguments);
        Map<MethodReference, Original<MethodReference>> originals = new IdentityHashMap<>();
        List<MethodReference> candidates = typeArguments == null ?
                javaTypes.infer(methods, arguments.types.size(), name,
                        java -> {
                            if (expected == SUnknown.instance && !(java.getUnderlying().getGenericReturnType() instanceof Class<?>)) {
                                targetDependentReturn = true;
                            }
                            var candidate = inferJavaMethod(java, arguments, arguments.deferred, expected, arguments.resolver);
                            if (!arguments.deferred.isEmpty()) {
                                var original = inferJavaMethod(java, arguments, Map.of(), expected, null);
                                if (original.violation() == null) {
                                    if (candidate.violation() != null) {
                                        return original;
                                    }
                                    SType before = original.method().getReturn();
                                    SType after = candidate.method().getReturn();
                                    // A raw Java CompletableFuture exposes get(), which
                                    // the script Future view does not. Keep that API
                                    // unless a target requests the typed result.
                                    boolean preserve = before.equals(after) || before instanceof SClassType &&
                                            after instanceof SFuture && (expected == null || expected.isSyntheticType());
                                    originals.put(candidate.method(), new Original<>(original.method(), preserve));
                                }
                            }
                            return candidate;
                        }) :
                javaTypes.specialize(name.value, methods, typeArguments);
        var result = bindInvocableArguments(invocation.arguments, candidates, UnknownMethodReference.instance, arguments, originals);
        if (result.noInvocables) {
            if (methods.isEmpty()) {
                addDiagnostic(BinderErrors.MemberDoesNotExist, name, owner, name.value);
            }
        } else if (result.noOverload) {
            addDiagnostic(BinderErrors.NoOverloadedMethods, name, name.value,
                    invocation.arguments.arguments.size(), formatCandidates(candidates));
        } else if (result.noArgumentConversions) {
            addDiagnostic(BinderErrors.MethodInvalidArguments, invocation.arguments, name.value,
                    formatArgumentTypes(result.argumentsListNode), formatCandidates(candidates));
        }
        return result;
    }

    private NativeMethodReference.Specialization inferJavaMethod(
            NativeMethodReference method, InvocationArguments arguments, Map<Integer, TypeSignature> deferred,
            @Nullable SType expected, JavaInvocable.@Nullable ArgumentResolver resolver
    ) {
        JavaInvocable.CallbackResolver returns =
                (index, target, bound) -> inferCallbackReturns(arguments.expressions.get(index), target, bound);
        boolean hasTarget = expected != null && !expected.isSyntheticType() && expected != SVoidType.instance;
        if (hasTarget && resolver != null) {
            // A List<String> result fits Collection<String>, but a collector
            // producing that list is invariant in its result type. Let the
            // inner call complete the signature before applying a wider target.
            var standalone = method.infer(arguments.types, deferred, null, returns, resolver);
            if (standalone.violation() == null && standalone.method().getOpenResult() == null &&
                    standalone.method().getReturn().isInstanceOf(expected) && referencesFit(standalone.method(), arguments)) {
                return standalone;
            }
        }
        var candidate = method.infer(arguments.types, deferred, expected, returns, resolver);
        if (!hasTarget || arguments.types.stream().noneMatch(SMethodGroup.class::isInstance)) {
            return candidate;
        }
        // A reference returning String can also supply Object. If inferring
        // Optional<String> would lose an Optional<Object> target, let the
        // target determine the slot and check the reference against it.
        SType result = candidate.method().getReturn();
        boolean compatible = result.isInstanceOf(expected) || SType.implicitCastTo(result, expected.getInputType()) != null;
        if (result.equals(expected) || compatible && referencesFit(candidate.method(), arguments)) {
            return candidate;
        }
        var fallback = method.infer(arguments.types, deferred, expected,
                (index, target, bound) -> arguments.types.get(index) instanceof SMethodGroup ? List.of() :
                        returns.resolve(index, target, bound), resolver);
        return fallback.violation() == null && fallback.method().getReturn().isInstanceOf(expected) ? fallback : candidate;
    }

    // One arm can infer List<String>, which fits Collection<String> but
    // excludes a sibling such as Collections::emptySet. Check both before
    // committing to the narrower signature.
    private boolean referencesFit(NativeMethodReference method, InvocationArguments arguments) {
        var parameters = method.getParameterTypes();
        for (int i = 0; i < arguments.types.size(); i++) {
            if (arguments.types.get(i) instanceof SMethodGroup &&
                    getConversionInfo(arguments.expressions.get(i), parameters.get(i)) == null) {
                return false;
            }
        }
        return true;
    }

    private BoundExpressionNode bindBaseMethodCall(InvocationExpressionNode invocation, @Nullable BoundTypeArgumentListNode typeArguments, @Nullable SType expected) {
        MemberAccessExpressionNode memberAccessNode = (MemberAccessExpressionNode) invocation.callee;
        BaseExpressionNode baseNode = (BaseExpressionNode) memberAccessNode.callee;

        if (!context.isClassMethod() || !context.isDeclaredClass()) {
            addDiagnostic(BinderErrors.BaseInvalidContext, baseNode);
            // TODO: add parameters
            return new BoundInvalidExpressionNode(List.of(), List.of(invocation), invocation.getRange());
        }

        String methodName = memberAccessNode.name.value;
        SType baseType = context.getClassType().getBaseType();

        // intentionally skip extension methods
        List<MethodReference> candidates = MemberLookup.getMethods(baseType).stream()
                .filter(m -> !m.isStatic())
                .filter(m -> m.getVisibility() == Visibility.PUBLIC ||
                        (m.getVisibility() == Visibility.PROTECTED &&
                                isProtectedMemberAccessible(m.getOwner(), context.getClassType(), false)))
                .filter(m -> m.getName().equals(methodName))
                .filter(m -> !(m instanceof NativeMethodReference ref) || context.isMethodVisible(ref.getUnderlying()))
                .toList();
        if (candidates.isEmpty()) {
            addDiagnostic(
                    BinderErrors.MemberDoesNotExist,
                    memberAccessNode.name,
                    baseType.toString(), methodName);
            // TODO: add parameters
            return new BoundInvalidExpressionNode(List.of(), List.of(invocation), invocation.getRange());
        }

        var result = bindMethodArguments(invocation, typeArguments, candidates, memberAccessNode.name, baseType, expected);
        BoundMethodNode methodNode = new BoundMethodNode(memberAccessNode.name, result.invocable);
        verifyMethodAccessible(
                result.invocable,
                memberAccessNode.name,
                BoundCallTarget.AccessStrategy.DIRECT);
        return new BoundBaseMethodInvocationExpressionNode(
                invocation,
                methodNode,
                new BoundCallTarget(
                        result.invocable,
                        BoundCallTarget.DispatchKind.BASE,
                        BoundCallTarget.AccessStrategy.DIRECT),
                typeArguments,
                result.argumentsListNode,
                result.argumentsListNode.getRefVariables(),
                invocation.getRange());
    }

    private record LambdaTrial(List<BoundExpressionNode> returns, boolean failed, boolean targetDependent) {}

    // Nested overloaded calls revisit the same syntax under several possible
    // outer lambdas. Probes only use types and conversions, never emit code.
    // Outer parameters get fresh symbols on each retry, so key by the types
    // visible to the body, preserving capture identity and write restrictions.
    private static class Trials<T> extends ParserTreeVisitor {
        // Nested overloads can construct exponentially many distinct targets
        // for a single expression. Bound retries at that site, not call depth.
        private static final int MAX_ARGUMENT_TARGETS = 32;
        private int argumentTargets;
        private boolean exhausted;
        private record Local(Class<?> kind, SType read, SType write, boolean canSet) {}
        private record Key(List<SType> inputs, List<SType> writeTypes, SType result, Map<String, Local> locals) {}

        private final Set<String> names = new HashSet<>();
        private final Map<Key, T> results = new HashMap<>();
        private final Map<Class<?>, SClassType> captures = new HashMap<>();

        // A wildcard belongs to the argument expression. Retrying its
        // enclosing call must preserve that identity too, even when the
        // capture passes through another method's type variable.
        SType capture(SType source) {
            if (source instanceof SClassType type && type.getSignature() != null &&
                    type.getSignature().arguments().stream().anyMatch(TypeSignature.Wildcard.class::isInstance)) {
                var previous = captures.get(type.getJavaClass());
                if (previous != null) {
                    return type.captureForRetry(previous);
                }
                var captured = type.capture();
                captures.put(type.getJavaClass(), captured);
                return captured;
            }
            return source.capture();
        }

        Trials(ExpressionNode expression) {
            if (expression instanceof LambdaExpressionNode lambda) {
                lambda.body.accept(this);
                for (var parameter : lambda.parameters.getNodes()) {
                    names.remove(parameter.value);
                }
            } else {
                expression.accept(this);
            }
        }

        @Override
        public void visit(NameExpressionNode node) {
            names.add(node.value);
        }

        @Override
        public void visit(CustomTypeNode node) {
            names.add(node.value);
        }

        Key key(CompilerContext context, @Nullable SFunctionalInterface target, SType result) {
            Map<String, Local> locals = new HashMap<>();
            for (String name : names) {
                SymbolRef ref = context.getLocalSymbol(name, false);
                if (ref != null && ref.get() instanceof Variable variable) {
                    locals.put(name, new Local(variable.getClass(), variable.getType(), variable.getWriteType(), variable.canSet()));
                }
            }
            return target == null ? new Key(List.of(), List.of(), result, locals) :
                    new Key(List.of(target.getActualParameters()), target.getParameterTypes(), result, locals);
        }
    }

    private static BoundExpressionNode unwrapParentheses(BoundExpressionNode argument) {
        while (argument instanceof BoundParenthesizedExpressionNode parenthesized) {
            argument = parenthesized.inner;
        }
        return argument;
    }

    private Stream<BoundExpressionNode> callbackBranches(BoundExpressionNode argument) {
        argument = unwrapParentheses(argument);
        if (argument instanceof BoundConditionalExpressionNode conditional && argument.type instanceof SMethodGroup) {
            return Stream.concat(callbackBranches(conditional.whenTrue), callbackBranches(conditional.whenFalse));
        }
        return Stream.of(argument);
    }

    private List<CallbackReturn> inferCallbackReturns(BoundExpressionNode argument, SFunctionalInterface target, @Nullable SType bound) {
        // A standalone script function has historically been checked against
        // the inferred signature. Using it to infer new overloads can change
        // which Java method is invoked by existing calls.
        if (unwrapParentheses(argument) instanceof BoundFunctionGroupExpressionNode) {
            return List.of();
        }
        return callbackBranches(argument).flatMap(branch -> inferBranchReturns(branch, target, bound)).toList();
    }

    private Stream<CallbackReturn> inferBranchReturns(BoundExpressionNode argument, SFunctionalInterface target, @Nullable SType bound) {
        if (argument instanceof BoundFunctionGroupExpressionNode group) {
            var matches = group.candidates.stream().map(Function::getFunctionType)
                    .filter(f -> f.parametersMatchWithBoxing(target)).toList();
            return matches.size() == 1 ? Stream.of(new CallbackReturn(matches.getFirst().getReturnType())) : Stream.empty();
        }
        if (argument instanceof BoundMethodGroupExpressionNode group) {
            // A callback's inputs can fix the return of a method reference
            // before the surrounding call knows its own result type. Don't
            // let the erasure of an open return preempt a later target.
            var method = resolveMethodReference(group, target.getParameterTypes(), bound);
            if (method == null || method instanceof JavaInvocable java && java.getOpenResult() != null) {
                return Stream.empty();
            }
            return Stream.of(new CallbackReturn(method.getReturn()));
        }
        if (!(argument instanceof BoundUnconvertedLambdaExpressionNode lambda)) {
            // A typed callback on one arm can supply the result that a
            // generic reference like Collections::emptyList leaves open.
            var callback = getFunctionalInterface(argument.type);
            return callback == null ? Stream.empty() : Stream.of(new CallbackReturn(callback.getReturnType()));
        }
        // A conditional is represented as a method group, so the initial
        // arity check for a standalone lambda did not see this branch.
        if (getConversionInfo(lambda, target) == null) {
            return Stream.empty();
        }
        var trial = tryLambda(lambda, target, bound == null ? SUnknown.instance : bound);
        if (bound != null && trial.failed) {
            return Stream.empty();
        }
        return trial.returns.stream().flatMap(result -> trial.targetDependent ?
                lambdaReturns(result) : Stream.of(new CallbackReturn(result.type)));
    }

    private Stream<CallbackReturn> lambdaReturns(BoundExpressionNode expression) {
        // Two factories can have the same erased result but independent
        // variables, e.g. List.of() and Collections.emptyList().
        expression = unwrapParentheses(expression);
        if (expression instanceof BoundConditionalExpressionNode conditional) {
            return Stream.concat(lambdaReturns(conditional.whenTrue), lambdaReturns(conditional.whenFalse));
        }
        if (expression instanceof BoundImplicitCastExpressionNode cast &&
                (cast.operand.type == SNull.instance || cast.operand.type == SNever.instance)) {
            return Stream.empty();
        }
        return Stream.of(new CallbackReturn(expression.type, inferenceResult(expression, true)));
    }

    private LambdaTrial tryLambda(BoundUnconvertedLambdaExpressionNode lambda, SFunctionalInterface target, SType result) {
        var trials = lambdaTrials.computeIfAbsent(lambda.syntaxNode, Trials::new);
        var key = trials.key(context, target, result);
        return trials.results.computeIfAbsent(key, ignored -> {
            // Only the final binding may lift variables or emit diagnostics.
            Binder trial = new Binder(this);
            trial.bindLambdaExpression(lambda.syntaxNode, target, target.getRawReturnType(), result,
                    target.getRawParameters(), target.getActualParameters());
            return new LambdaTrial(trial.inferredReturns, trial.failedNestedCall || !trial.diagnostics.isEmpty(), trial.targetDependentReturn);
        });
    }

    private BoundExpressionNode convertReturn(BoundExpressionNode expression, SType expected) {
        if (inferredReturns != null && trialLambdaFrame == context.getFrame().getFunction()) {
            inferredReturns.add(expression);
            if (expected == SUnknown.instance) {
                return expression;
            }
        }
        return convert(expression, expected);
    }

    private BoundExpressionNode bindUnconvertedLambda(BoundUnconvertedLambdaExpressionNode node, SFunction target) {
        if (target instanceof SFunctionalInterface functionalInterface) {
            return bindLambdaExpression(
                    node.syntaxNode,
                    target,
                    functionalInterface.getRawReturnType(),
                    functionalInterface.getActualReturnType(),
                    functionalInterface.getRawParameters(),
                    functionalInterface.getActualParameters());
        } else {
            return bindLambdaExpression(
                    node.syntaxNode,
                    target,
                    target.getReturnType(),
                    target.getReturnType(),
                    target.getParameterTypes().toArray(new SType[0]),
                    target.getParameterTypes().toArray(new SType[0]));
        }
    }

    private BoundLambdaExpressionNode bindLambdaExpression(
            LambdaExpressionNode node,
            SFunction functionType,
            SType rawReturnType,
            SType actualReturnType,
            SType[] rawParameterTypes,
            SType[] actualParameterTypes
    ) {
        int parametersCount = actualParameterTypes.length;
        if (node.parameters.size() != parametersCount) {
            throw new InternalException("Lambda parameters count mismatch.");
        }

        pushFunctionScope(actualReturnType, false);
        // A bound retry needs the expression's own type before conversion.
        // Returns from a nested lambda belong to a different function.
        if (inferredReturns != null && trialLambdaFrame == null) {
            trialLambdaFrame = context.getFrame();
        }

        for (int i = 0; i < parametersCount; i++) {
            context.addLocalParameter2(null, rawParameterTypes[i], null);
        }

        List<BoundParameterNode> parameters = new ArrayList<>();
        for (int i = 0; i < parametersCount; i++) {
            NameExpressionNode name = node.parameters.getNodeAt(i);
            SType type = actualParameterTypes[i];
            SymbolRef symbolRef;
            if (context.hasLocalSymbol(name.value)) {
                symbolRef = new InvalidSymbolRef();
                addDiagnostic(BinderErrors.SymbolAlreadyDeclared, name, name.value);
            } else {
                SType writeType = functionType.getParameters().get(i).type();
                symbolRef = context.addLocalParameter2(name.value, type, writeType, node.parameters.getNodeAt(i).getRange());
            }
            TextRange range = name.getRange();
            BoundNameExpressionNode boundName = new BoundNameExpressionNode(name, symbolRef, type);
            parameters.add(new BoundParameterNode(boundName, type, range));
        }

        BoundStatementNode statement;
        if (functionType.isFunction() && node.body.is(ParserNodeType.EXPRESSION_STATEMENT)) {
            statement = rewriteAsReturnStatement((ExpressionStatementNode) node.body, actualReturnType);
        } else {
            statement = bindStatement(node.body);
        }

        List<LiftedVariable> lifted = context.getLifted();
        List<CapturedVariable> captured = context.getCaptured();

        popScope();

        return new BoundLambdaExpressionNode(
                node,
                parameters,
                statement,
                functionType,
                lifted,
                captured);
    }

    private BoundExpressionNode bindNameExpression(NameExpressionNode name, boolean invocationContext) {
        SymbolRef symbolRef = getSymbol(name.value);

        if (symbolRef != null) {
            Symbol symbol = symbolRef.get();
            if (symbol instanceof FunctionGroup group) {
                return new BoundFunctionGroupExpressionNode(name, group.getFunctions());
            } else if (symbol instanceof TypeAliasSymbol || symbol instanceof ClassSymbol) {
                CustomTypeNode custom = new CustomTypeNode(name.token);
                BoundTypeNode typeNode = symbol instanceof ClassSymbol ?
                        new BoundDeclaredClassTypeNode(custom, symbolRef) :
                        new BoundAliasedTypeNode(custom, symbolRef);
                return new BoundStaticReferenceExpression(name, typeNode, new SStaticTypeReference(typeNode.type));
            } else {
                return new BoundNameExpressionNode(name, symbolRef);
            }
        }

        if (context.isClassMethod() && !context.isExtension()) {
            TextRange start = name.getRange().getStart();
            ThisExpressionNode implicitThis = new ThisExpressionNode(new Token(TokenType.THIS, start));
            BoundExpressionNode member = tryBindMemberAccess(
                    new MemberAccessExpressionNode(implicitThis, new Token(TokenType.DOT, start), name),
                    new BoundThisExpressionNode(implicitThis, context.getClassType()),
                    invocationContext);
            if (member != null) {
                return member;
            }
        }

        BoundCustomTypeNode typeNode = javaTypes.resolve(new CustomTypeNode(name.token));
        if (typeNode != null) {
            if (typeNode.type == SUnknown.instance) {
                return new BoundNameExpressionNode(name, new InvalidSymbolRef(), SUnknown.instance);
            }
            return new BoundStaticReferenceExpression(name, typeNode, new SStaticTypeReference(typeNode.type));
        }

        addDiagnostic(
                BinderErrors.NameDoesNotExist,
                name,
                name.value);
        return new BoundNameExpressionNode(name, new InvalidSymbolRef(), SUnknown.instance);
    }

    private BoundThisExpressionNode bindThisExpression(ThisExpressionNode expression) {
        // TODO: A lambda inside a class method cannot capture this directly (B045).
        // Assigning this to a local before creating the lambda works around it.
        if (context.isClassMethod()) {
            if (context.isDeclaredClass()) {
                return new BoundThisExpressionNode(expression, context.getClassType());
            }
            if (context.isExtension()) {
                return new BoundThisExpressionNode(expression, context.getExtensionType());
            }
            throw new InternalException();
        } else {
            addDiagnostic(BinderErrors.ThisInvalidContext, expression);
            return new BoundThisExpressionNode(expression, SUnknown.instance);
        }
    }

    private BoundExpressionNode bindBaseExpression(BaseExpressionNode expression) {
        addDiagnostic(BinderErrors.BaseInvalidUse, expression);
        return new BoundInvalidExpressionNode(List.of(), List.of(expression), expression.getRange());
    }

    private BoundStaticReferenceExpression bindStaticReferenceExpression(StaticReferenceNode node) {
        BoundTypeNode typeNode = bindType(node.typeNode);
        return new BoundStaticReferenceExpression(node, typeNode, new SStaticTypeReference(typeNode.type));
    }

    private BoundArrayCreationExpressionNode bindArrayCreationExpression(ArrayCreationExpressionNode expression) {
        BoundTypeNode typeNode = bindType(expression.typeNode);
        checkArrayCreation(typeNode);
        BoundExpressionNode lengthExpression = convert(bindExpression(expression.lengthExpression), SInt.instance);
        return new BoundArrayCreationExpressionNode(expression, typeNode, lengthExpression);
    }

    private BoundExpressionNode bindArrayInitializerExpression(ArrayInitializerExpressionNode expression) {
        BoundTypeNode typeNode = bindType(expression.typeNode);
        checkArrayCreation(typeNode);
        if (!(typeNode.type instanceof SArrayType type)) {
            if (typeNode.type != SUnknown.instance) {
                addDiagnostic(BinderErrors.ArrayInitializerRequiresArrayType, expression.typeNode);
            }
            return new BoundInvalidExpressionNode(List.of(), List.of(expression), expression.getRange());
        }

        List<BoundExpressionNode> items = new ArrayList<>(expression.list.size());
        for (ExpressionNode e : expression.list.getNodes()) {
            items.add(bindAndConvert(e, type.getElementsType()));
        }

        return new BoundArrayInitializerExpressionNode(expression, typeNode, items);
    }

    private BoundObjectCreationExpressionNode bindObjectCreationExpressionNode(ObjectCreationExpressionNode expression, @Nullable SType expected) {
        ParameterizedTypeNode diamond = expression.typeNode instanceof ParameterizedTypeNode type && type.isDiamond() ? type : null;
        BoundTypeNode base = bindType(diamond == null ? expression.typeNode : diamond.base);
        SType type = base.type;
        if (diamond != null && javaTypes.genericClass(base) == null) {
            type = SUnknown.instance;
        }
        if (type.isAbstract()) {
            addDiagnostic(BinderErrors.CannotInstantiateAbstractClass, expression);
        }

        List<ConstructorReference> candidates = type.getConstructors().stream()
                .filter(this::isConstructorAccessibleForObjectCreation)
                .toList();
        var result = bindConstructorArguments(expression, expression.arguments, type, candidates, diamond != null, expected);
        BoundTypeNode typeNode = base;
        if (diamond != null) {
            if (result.invocable instanceof NativeConstructorReference constructor) {
                SClassType owner = (SClassType) constructor.getOwner();
                type = base.type instanceof SCustomType ? new SCustomType(owner) : owner;
            }
            typeNode = new BoundParameterizedTypeNode(diamond, base, List.of(),
                    result.invocable == UnknownConstructorReference.instance ? SUnknown.instance : type);
        }

        return new BoundObjectCreationExpressionNode(
                expression,
                typeNode,
                result.invocable,
                result.argumentsListNode);
    }

    private BindInvocableArgsResult<ConstructorReference> bindConstructorArguments(
            ParserNode call, ArgumentsListNode node, SType owner, List<ConstructorReference> candidates,
            boolean diamond, @Nullable SType expected
    ) {
        var arguments = bindArguments(node);
        int count = arguments.types.size();
        if (diamond && owner != SUnknown.instance && expected == SUnknown.instance) {
            targetDependentReturn = true;
        }

        Map<ConstructorReference, Original<ConstructorReference>> originals = Map.of();
        JavaInvocable.BoundViolation violation = null;
        if (diamond || candidates.stream().anyMatch(c -> c instanceof NativeConstructorReference java &&
                java.getParameterCount() == count && java.canInferTypeArguments())) {
            originals = new IdentityHashMap<>();
            List<ConstructorReference> inferred = new ArrayList<>();
            for (var candidate : candidates) {
                if (!(candidate instanceof NativeConstructorReference constructor) || constructor.getParameterCount() != count) {
                    continue;
                }
                if (diamond || constructor.canInferTypeArguments()) {
                    var specialization = inferConstructor(constructor, arguments, diamond, expected, originals);
                    if (specialization.violation() != null) {
                        violation = specialization.violation();
                        continue;
                    }
                    candidate = specialization.constructor();
                }
                inferred.add(candidate);
            }
            if (!inferred.isEmpty() || violation != null) {
                candidates = inferred;
            }
        }

        var result = bindInvocableArguments(node, candidates, UnknownConstructorReference.instance, arguments, originals);
        if (result.noInvocables && violation != null) {
            addDiagnostic(BinderErrors.InvalidTypeArgumentBound,
                    call instanceof ObjectCreationExpressionNode creation ? creation.typeNode : call,
                    violation.argument(), violation.bound(), violation.parameter());
        } else if (result.noInvocables && call instanceof ConstructorInitializerNode) {
            addDiagnostic(BinderErrors.NoConstructors, call, owner.toString());
        } else if (result.noOverload) {
            if (owner != SUnknown.instance) {
                addDiagnostic(BinderErrors.NoOverloadedConstructors, call, owner.toString(), count, formatCandidates(candidates));
            }
        } else if (result.noArgumentConversions) {
            addDiagnostic(BinderErrors.ConstructorInvalidArguments, node, owner,
                    formatArgumentTypes(result.argumentsListNode), formatCandidates(candidates));
        }
        return result;
    }

    private NativeConstructorReference.Specialization inferConstructor(
            NativeConstructorReference constructor, InvocationArguments arguments, boolean diamond, @Nullable SType expected,
            Map<ConstructorReference, Original<ConstructorReference>> originals
    ) {
        JavaInvocable.CallbackResolver returns =
                (index, target, bound) -> inferCallbackReturns(arguments.expressions.get(index), target, bound);
        var refined = constructor.infer(diamond, arguments.types, arguments.deferred, expected, returns, arguments.resolver);
        if (!arguments.deferred.isEmpty()) {
            var original = constructor.infer(diamond, arguments.types, Map.of(), expected, returns, null);
            if (original.violation() == null) {
                if (refined.violation() != null) {
                    return original;
                }
                boolean preserve = refined.constructor().getOwner().equals(original.constructor().getOwner());
                originals.put(refined.constructor(), new Original<>(original.constructor(), preserve));
            }
        }
        if (refined.violation() != null && (!arguments.deferred.isEmpty() ||
                arguments.expressions.stream().flatMap(this::callbackBranches)
                        .anyMatch(BoundUnconvertedLambdaExpressionNode.class::isInstance))) {
            // An open call such as List::of() can fail U extends T until T
            // supplies its target. Retry without the open results, retaining
            // all concrete evidence. Argument conversion checks the new targets.
            var inputs = new ArrayList<>(arguments.types);
            arguments.deferred.keySet().forEach(index -> inputs.set(index, SUnknown.instance));
            var bounded = constructor.infer(diamond, inputs, Map.of(), expected,
                    (index, target) -> returns.resolve(index, target, null).stream()
                            .filter(result -> result.open() == null).map(CallbackReturn::type).toList());
            if (bounded.violation() == null) {
                return bounded;
            }
        }
        return refined;
    }

    private <T extends Invocable> BindInvocableArgsResult<T> bindInvocableArguments(ArgumentsListNode argumentsListNode, List<T> candidates) {
        if (candidates.size() != 1) {
            throw new InternalException();
        }
        return bindInvocableArguments(argumentsListNode, candidates, null);
    }

    private <T extends Invocable> BindInvocableArgsResult<T> bindInvocableArguments(ArgumentsListNode argumentsListNode, List<T> candidates, @Nullable T unknown) {
        return bindInvocableArguments(argumentsListNode, candidates, unknown, bindArguments(argumentsListNode), Map.of());
    }

    private record ArgumentTrial(BoundExpressionNode expression, SType source, boolean failed, boolean targetDependent) {}

    private record InvocationArguments(
            List<BoundExpressionNode> expressions, List<SType> types, ArgumentTrial[] trials,
            Map<Integer, TypeSignature> deferred, JavaInvocable.@Nullable ArgumentResolver resolver
    ) {}

    private enum ArgumentMatch { MATCH, TARGETED, DISCARD, FAILED }

    private ArgumentMatch checkLambdas(List<BoundExpressionNode> arguments, List<SType> parameters, ConversionCost cost) {
        ArgumentMatch match = ArgumentMatch.MATCH;
        for (int i = 0; i < arguments.size(); i++) {
            BoundExpressionNode argument = arguments.get(i);
            if (!(argument.type instanceof SUnconvertedLambda || argument.type instanceof SMethodGroup)) {
                continue;
            }
            SFunctionalInterface target = getFunctionalInterface(parameters.get(i).getInputType());
            if (target == null) {
                continue;
            }
            for (var branch : callbackBranches(argument).toList()) {
                if (branch instanceof BoundUnconvertedLambdaExpressionNode lambda) {
                    ArgumentMatch result = checkLambda(lambda, target, cost);
                    if (result.compareTo(match) > 0) {
                        match = result;
                    }
                }
            }
        }
        return match;
    }

    private ArgumentMatch checkLambda(BoundUnconvertedLambdaExpressionNode lambda, SFunctionalInterface target, ConversionCost cost) {
        // Reuse the inference probe. Rebinding at every level would
        // double the work for each nested lambda that captures a local.
        var trial = tryLambda(lambda, target, target.isFunction() ? SUnknown.instance : SVoidType.instance);
        if (trial.failed || !matchLambdaReturns(trial, target, cost)) {
            // A call such as () => Collections::emptyList() can become
            // applicable once the SAM's return type is known.
            if (!trial.targetDependent || tryLambda(lambda, target, target.getReturnType()).failed) {
                return ArgumentMatch.FAILED;
            }
            // Prefer an existing value match over one requiring a new
            // target-dependent cast. Discarding a value still ranks last.
            return ArgumentMatch.TARGETED;
        }
        if (!target.isFunction() && lambda.syntaxNode.body instanceof ExpressionStatementNode) {
            // A value-producing expression should prefer Callable over Runnable.
            return ArgumentMatch.DISCARD;
        }
        return ArgumentMatch.MATCH;
    }

    private boolean matchLambdaReturns(LambdaTrial trial, SFunctionalInterface target, ConversionCost cost) {
        for (var result : trial.returns) {
            ConversionInfo conversion = getConversionInfo(result, target.getReturnType());
            if (result.type == SVoidType.instance || conversion == null) {
                return false;
            }
            cost.recordBoxedConversion(conversion);
        }
        return true;
    }

    // Only branches that can produce the value of the expression receive
    // its target. A condition, receiver or nested call argument does not.
    private static boolean anyResult(ExpressionNode expression, Predicate<ExpressionNode> matches) {
        if (matches.test(expression)) {
            return true;
        }
        return switch (expression) {
            case ParenthesizedExpressionNode group -> anyResult(group.inner, matches);
            case BinaryExpressionNode binary -> binary.operator.operator == BinaryOperator.NULL_COALESCING &&
                    (anyResult(binary.left, matches) || anyResult(binary.right, matches));
            case ConditionalExpressionNode conditional -> anyResult(conditional.whenTrue, matches) || anyResult(conditional.whenFalse, matches);
            default -> false;
        };
    }

    private static boolean canUseTarget(ExpressionNode expression) {
        return switch (expression) {
            case InvocationExpressionNode call -> call.typeArguments == null;
            case ObjectCreationExpressionNode creation -> creation.typeNode instanceof ParameterizedTypeNode type && type.isDiamond();
            case CollectionExpressionNode ignored -> true;
            default -> false;
        };
    }

    private ArgumentTrial tryArgument(ExpressionNode node, SType expected) {
        var trials = argumentTrials.computeIfAbsent(node, Trials::new);
        var key = trials.key(context, null, expected);
        if (expected != SUnknown.instance && !trials.results.containsKey(key) &&
                ++trials.argumentTargets > Trials.MAX_ARGUMENT_TARGETS) {
            trials.exhausted = true;
            return new ArgumentTrial(new BoundInvalidExpressionNode(List.of(), node.getRange()), SUnknown.instance, true, false);
        }
        return trials.results.computeIfAbsent(key, ignored -> {
            Binder trial = new Binder(this);
            BoundExpressionNode expression = trial.bindArgumentExpression(node, expected, false);
            return new ArgumentTrial(expression, trials.capture(expression.type),
                    trial.failedNestedCall || !trial.diagnostics.isEmpty(), trial.targetDependentReturn);
        });
    }

    private static @Nullable TypeSignature inferenceResult(BoundExpressionNode expression, boolean includeDeferred) {
        return switch (expression) {
            case BoundMethodInvocationExpressionNode call when call.typeArguments == null &&
                    call.method.method instanceof NativeMethodReference method ->
                    includeDeferred ? method.getDeferredResult() : method.getOpenResult();
            case BoundObjectCreationExpressionNode creation when creation.constructor instanceof NativeConstructorReference constructor ->
                    includeDeferred ? constructor.getDeferredResult() : constructor.getOpenResult();
            case BoundParenthesizedExpressionNode group -> inferenceResult(group.inner, includeDeferred);
            case BoundBinaryExpressionNode binary when binary.operator.operation.getOperator() == BinaryOperator.NULL_COALESCING -> {
                // The wider operand supplies the result. An open factory on
                // that side may narrow once the surrounding call has a target.
                if (!binary.left.type.equals(binary.type)) {
                    yield binary.right.type.equals(binary.type) ? inferenceResult(binary.right, includeDeferred) : null;
                }
                TypeSignature left = inferenceResult(binary.left, includeDeferred);
                if (!binary.right.type.equals(binary.type) ||
                        binary.right instanceof BoundImplicitCastExpressionNode cast && cast.operand.type == SNever.instance) {
                    yield left;
                }
                yield left != null && inferenceResult(binary.right, includeDeferred) != null ? left : null;
            }
            case BoundCollectionExpressionNode collection -> {
                TypeSignature element = null;
                for (var item : collection.list) {
                    element = inferenceResult(item, includeDeferred);
                    if (element == null) {
                        yield null;
                    }
                }
                yield element == null ? null : new TypeSignature.Array(element);
            }
            case BoundConditionalExpressionNode conditional -> {
                // TODO: Different open signatures can still share an element type.
                // collect(flag ? Collectors::toList() : Collectors::toUnmodifiableList())
                // currently loses the stream element type and produces List<Object>.
                TypeSignature first = inferenceResult(conditional.whenTrue, includeDeferred);
                yield first != null && first.equals(inferenceResult(conditional.whenFalse, includeDeferred)) ? first : null;
            }
            default -> null;
        };
    }

    private InvocationArguments bindArguments(ArgumentsListNode node) {
        List<BoundExpressionNode> arguments = new ArrayList<>(node.arguments.size());
        List<SType> types = new ArrayList<>(node.arguments.size());
        ArgumentTrial[] trials = new ArgumentTrial[node.arguments.size()];
        Map<Integer, TypeSignature> deferred = new LinkedHashMap<>();
        boolean retryFailed = false;
        for (ExpressionNode argument : node.arguments.getNodes()) {
            if (anyResult(argument, expr -> canUseTarget(expr) ||
                    expr instanceof BinaryExpressionNode binary && binary.operator.operator == BinaryOperator.NULL_COALESCING)) {
                int index = arguments.size();
                ArgumentTrial trial = tryArgument(argument, SUnknown.instance);
                trials[index] = trial;
                retryFailed |= trial.targetDependent && trial.failed;
                arguments.add(trial.expression);
                types.add(trial.source);
                TypeSignature open = trial.targetDependent ? inferenceResult(trial.expression, true) : null;
                if (open != null) {
                    deferred.put(index, open);
                }
            } else {
                var bound = bindArgumentExpression(argument, null, false);
                arguments.add(bound);
                types.add(bound.type.capture());
            }
        }
        JavaInvocable.ArgumentResolver resolver = deferred.isEmpty() && !retryFailed ? null : (index, target) -> {
            ArgumentTrial trial = trials[index];
            if (trial == null || !trial.targetDependent || !trial.failed && !deferred.containsKey(index)) {
                return null;
            }
            var retry = tryArgument(node.arguments.getNodeAt(index), target);
            if (retry.failed || inferenceResult(retry.expression, false) != null) {
                return null;
            }
            return retry.source.isInstanceOf(target) ? retry.source : null;
        };
        return new InvocationArguments(arguments, types, trials, deferred, resolver);
    }

    private record Original<T>(T invocable, boolean preserveResult) {}

    // Deferring an inner call can narrow a sibling's common type too far.
    // Keep the original specialization if narrowing fails, and preserve its
    // overload priority when it already accepted all the arguments.
    private <T extends Invocable> @Nullable ArgumentsCast<T> matchCandidate(
            ArgumentsListNode node, InvocationArguments bound, T candidate, @Nullable Original<T> original,
            @Nullable T unknown, boolean overloaded
    ) {
        var refined = matchArguments(node, bound, candidate, unknown, overloaded);
        if (original == null || refined != null && refined.match == ArgumentMatch.MATCH) {
            return refined;
        }
        var fallback = matchArguments(node, bound, original.invocable, unknown, overloaded);
        // If both probes failed, retain the open result for an enclosing
        // call to retry. The fallback may already have erased its variables.
        if (fallback == null || refined != null && fallback.match == ArgumentMatch.FAILED) {
            return refined;
        }
        if (refined == null || refined.match == ArgumentMatch.FAILED) {
            return fallback;
        }
        if (fallback.match == ArgumentMatch.MATCH && refined.match == ArgumentMatch.TARGETED) {
            if (original.preserveResult) {
                return fallback;
            }
            return new ArgumentsCast<>(candidate, refined.conversions, refined.targets, fallback.match, fallback.cost);
        }
        return refined;
    }

    private <T extends Invocable> @Nullable ArgumentsCast<T> matchArguments(
            ArgumentsListNode argumentsListNode, InvocationArguments bound, T invocable, @Nullable T unknown, boolean overloaded
    ) {
        List<BoundExpressionNode> arguments = bound.expressions;
        int argumentsSize = arguments.size();
        if (invocable == unknown) {
            return new ArgumentsCast<>(unknown, Collections.nCopies(argumentsSize, new ConversionInfo(ConversionType.IDENTITY)),
                    new BitSet(), ArgumentMatch.MATCH, new ConversionCost());
        }

        List<SType> parameterTypes = invocable.getParameterTypes();
        List<ConversionInfo> conversions = new ArrayList<>();
        BitSet targets = new BitSet();
        boolean failed = false;
        ConversionCost cost = new ConversionCost();
        for (int i = 0; i < parameterTypes.size(); i++) {
            SType expected = parameterTypes.get(i);
            BoundExpressionNode argument = arguments.get(i);
            ConversionInfo conversion = getConversionInfo(argument, bound.types.get(i), expected);
            ArgumentTrial trial = bound.trials[i];
            // An already compatible call keeps its original specialization.
            // Only this candidate may use its parameter as a new target.
            if (trial != null && trial.targetDependent && (conversion == null || trial.failed)) {
                var retry = tryArgument(argumentsListNode.arguments.getNodeAt(i), expected);
                if (!retry.failed || trial.failed) {
                    conversion = getConversionInfo(retry.expression, retry.source, expected);
                    targets.set(i);
                    failed |= retry.failed;
                }
            }
            if (conversion == null) {
                return null;
            }
            conversions.add(conversion);
            if (conversion.type() == ConversionType.IMPLICIT_CAST) {
                cost.casts++;
                cost.recordBoxedConversion(conversion);
            }
        }
        // Keep an erroneous lambda as a fallback so the normal
        // binding pass can report the actual error in its body.
        ArgumentMatch match = invocable instanceof JavaInvocable &&
                (overloaded || inferredReturns != null) ?
                checkLambdas(arguments, parameterTypes, cost) : ArgumentMatch.MATCH;
        if (failed) {
            match = ArgumentMatch.FAILED;
        } else if (!targets.isEmpty() && match == ArgumentMatch.MATCH) {
            match = ArgumentMatch.TARGETED;
        }
        return new ArgumentsCast<>(invocable, conversions, targets, match, cost);
    }

    private <T extends Invocable> BindInvocableArgsResult<T> bindInvocableArguments(
            ArgumentsListNode argumentsListNode, List<T> candidates, @Nullable T unknown,
            InvocationArguments bound, Map<T, Original<T>> originals
    ) {
        List<BoundExpressionNode> arguments = bound.expressions;
        int argumentsSize = arguments.size();
        T matchedInvocable = unknown == null ? candidates.getFirst() : unknown;
        boolean noInvocables = candidates.isEmpty();
        boolean noOverloads = false;
        boolean noArgumentConversions = false;

        ArgumentsCast<T> selected = null;
        List<T> invocables = candidates.stream()
                .filter(c -> c == unknown || c.getParameters().size() == argumentsSize)
                .toList();
        if (invocables.isEmpty()) {
            noOverloads = true;
        } else {
            List<ArgumentsCast<T>> possibleArgumentsWithCasting = invocables
                    .stream()
                    .map(invocable -> matchCandidate(argumentsListNode, bound, invocable, originals.get(invocable), unknown, invocables.size() > 1))
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparing(ArgumentsCast<T>::match).thenComparing(ArgumentsCast::cost))
                    .toList();

            if (possibleArgumentsWithCasting.isEmpty()) {
                noArgumentConversions = true;
            } else {
                ArgumentsCast<T> overload = possibleArgumentsWithCasting.getFirst();
                for (int i = 1; i < possibleArgumentsWithCasting.size(); i++) {
                    var candidate = possibleArgumentsWithCasting.get(i);
                    if (candidate.match != overload.match || candidate.cost.compareTo(overload.cost) != 0) {
                        break;
                    }
                    if (prefersOverload(candidate, overload)) {
                        overload = candidate;
                    }
                }
                boolean reference = overload.invocable instanceof JavaInvocable &&
                        overload.conversions.stream().anyMatch(ConversionInfo::isMethodReference);
                // TODO: Ordinary expression lambdas can still tie in reflection order.
                // With Supplier<String> and Callable<String> overloads, f(() => "x")
                // can select a different overload on the next JVM run.
                if (overload.match == ArgumentMatch.TARGETED || reference && overload.match != ArgumentMatch.FAILED) {
                    // Different targets can insert different JVM casts.
                    // Do not choose between those casts in reflection order.
                    for (var candidate : possibleArgumentsWithCasting) {
                        if (candidate.match != overload.match || candidate.cost.compareTo(overload.cost) != 0) {
                            break;
                        }
                        if (candidate == overload || prefersOverload(overload, candidate)) {
                            continue;
                        }
                        if (reference) {
                            addDiagnostic(BinderErrors.AmbiguousMethodReferenceTarget, argumentsListNode);
                        } else if (candidate.targets.isEmpty() && overload.targets.isEmpty() &&
                                overload.invocable instanceof NativeMethodReference method) {
                            addDiagnostic(BinderErrors.AmbiguousLambdaTarget, argumentsListNode, method.getName());
                        } else {
                            addDiagnostic(BinderErrors.AmbiguousArgumentTarget, argumentsListNode);
                        }
                        break;
                    }
                }
                if (inferredReturns != null && overload.match == ArgumentMatch.FAILED) {
                    failedNestedCall = true;
                }
                selected = overload;
                matchedInvocable = overload.invocable;
            }
        }

        // Only the winning candidate may capture locals, register references,
        // check method policy or emit diagnostics. Also bind failed calls once
        // so the IDE still receives the argument tree and its diagnostics.
        List<SType> parameterTypes = selected != null && matchedInvocable != unknown ?
                matchedInvocable.getParameterTypes() : Collections.nCopies(argumentsSize, SUnknown.instance);
        for (int i = 0; i < argumentsSize; i++) {
            SType parameter = parameterTypes.get(i);
            if (bound.trials[i] != null) {
                boolean targeted = selected != null && selected.targets.get(i);
                if (inferredReturns != null) {
                    failedNestedCall |= !targeted && bound.trials[i].failed;
                    continue;
                }
                var node = argumentsListNode.arguments.getNodeAt(i);
                if (argumentTrials.get(node).exhausted) {
                    // Stop at this subtree instead of reporting the same
                    // exhausted search again at every deeper invocation.
                    addDiagnostic(BinderErrors.ArgumentInferenceLimit, node);
                    arguments.set(i, new BoundInvalidExpressionNode(List.of(), node.getRange()));
                    noArgumentConversions = false;
                    continue;
                }
                // A covariant literal must allocate the parameter's component
                // class so the callee can store any compatible implementation.
                // TODO: For <T> T id(T), let xs: List<string>[] = id([new ArrayList<string>()])
                // still allocates ArrayList[]. Storing a LinkedList<string> then throws ArrayStoreException.
                boolean literal = parameter.getInputType() instanceof SArrayType &&
                        !(arguments.get(i) instanceof BoundEmptyCollectionExpressionNode) &&
                        anyResult(node, CollectionExpressionNode.class::isInstance);
                arguments.set(i, bindArgumentExpression(node, targeted || literal ? parameter : null, false));
            }
            if (selected == null) {
                continue;
            }
            BoundExpressionNode argument = arguments.get(i);
            if (inferredReturns != null && matchedInvocable instanceof JavaInvocable &&
                    (argument.type instanceof SUnconvertedLambda || argument.type instanceof SMethodGroup)) {
                continue;
            }
            ConversionInfo conversion = selected.conversions.get(i);
            if (conversion.type() != ConversionType.IDENTITY) {
                arguments.set(i, convert(conversion, argument, parameter));
            }
        }

        BoundArgumentsListNode boundArgumentsListNode = new BoundArgumentsListNode(argumentsListNode, arguments);
        return new BindInvocableArgsResult<>(matchedInvocable, boundArgumentsListNode, noInvocables, noOverloads, noArgumentConversions);
    }

    private boolean prefersOverload(ArgumentsCast<?> candidate, ArgumentsCast<?> other) {
        if (!(candidate.invocable instanceof JavaInvocable left && other.invocable instanceof JavaInvocable right)) {
            return false;
        }
        if (isMoreSpecific(left, right)) {
            return true;
        }
        // Unrelated callback interfaces can both accept the same reference.
        // Prefer matching return boxing, then fewer adapted inputs. Multiple
        // references must agree on the winner.
        boolean better = false;
        for (int i = 0; i < candidate.conversions.size(); i++) {
            if (!candidate.conversions.get(i).isMethodReference() || !other.conversions.get(i).isMethodReference()) {
                continue;
            }
            var methods = candidate.conversions.get(i).references().toList();
            var others = other.conversions.get(i).references().toList();
            if (methods.size() != others.size()) {
                continue;
            }
            SFunction first = left.getParameterTypes().get(i).getInputType().getCallableType();
            SFunction second = right.getParameterTypes().get(i).getInputType().getCallableType();
            for (int j = 0; j < methods.size(); j++) {
                var a = methods.get(j);
                var b = others.get(j);
                boolean boxA = (a.result() instanceof SValueType) != (first.getReturnType() instanceof SValueType);
                boolean boxB = (b.result() instanceof SValueType) != (second.getReturnType() instanceof SValueType);
                int comparison = boxA != boxB ? Boolean.compare(boxA, boxB) :
                        Integer.compare(adaptedInputs(a, first), adaptedInputs(b, second));
                if (comparison > 0) {
                    return false;
                }
                better |= comparison < 0;
            }
        }
        return better && !isMoreSpecific(right, left);
    }

    private int adaptedInputs(ConversionInfo.Reference method, SFunction target) {
        var parameters = method.inputs();
        var inputs = target.getParameterTypes();
        int count = 0;
        for (int i = 0; i < inputs.size(); i++) {
            if (!inputs.get(i).equals(parameters.get(i))) {
                count++;
            }
        }
        return count;
    }

    // Reference upcasts cost no implicit conversions. For tied Java overloads
    // prefer a narrower signature over the order returned by reflection.
    private boolean isMoreSpecific(JavaInvocable method, JavaInvocable other) {
        // Inferring T = string for f(T) must not make it beat f(CharSequence).
        // Compare declarations after receiver substitution, then the inferred types.
        if (method.beforeInference() != method || other.beforeInference() != other) {
            var left = method.beforeInference().getParameterTypes();
            var right = other.beforeInference().getParameterTypes();
            if (narrower(left, right)) {
                return true;
            }
            if (narrower(right, left)) {
                return false;
            }
        }
        return narrower(method.getParameterTypes(), other.getParameterTypes());
    }

    private boolean narrower(List<SType> types, List<SType> others) {
        boolean narrower = false;
        for (int i = 0; i < types.size(); i++) {
            if (!types.get(i).isInstanceOf(others.get(i))) {
                return false;
            }
            narrower |= !others.get(i).isInstanceOf(types.get(i));
        }
        return narrower;
    }

    private @Nullable UnaryOperation resolveUnaryOperation(UnaryOperator operator, SType type) {
        if (type == SUnknown.instance) {
            return UndefinedUnaryOperation.instance;
        }

        for (UnaryOperation operation : declarationTable.appendExtensionUnaryOperations(type, type.getUnaryOperations())) {
            if (operation.getOperator() != operator) {
                continue;
            }
            if (operation.getOperandType().equals(type)) {
                return operation;
            }
        }

        return null;
    }

    private @Nullable BinaryOperationResolveResult resolveBinaryOperation(SType left, BinaryOperator operator, SType right, boolean allowLeftCast) {
        // A void call cannot be an operand or a conversion target for null.
        if (left == SVoidType.instance || right == SVoidType.instance) {
            return null;
        }
        BinaryOperation operation = resolveDirectBinaryOperation(left, operator, right);
        if (operation != null) {
            return new BinaryOperationResolveResult(operation);
        }

        if (!left.equals(right)) {
            // Integer ?? 5L needs both operands as boxed longs so the null
            // check happens before any conversion of the result to a primitive.
            if (operator == BinaryOperator.NULL_COALESCING && SBoxedType.of(left) != null && right instanceof SValueType value) {
                SBoxedType target = value.getBoxed();
                CastOperation widen = SType.implicitCastTo(left, target);
                if (widen != null) {
                    return new BinaryOperationResolveResult(
                            widen, resolveDirectBinaryOperation(target, operator, target), SType.implicitCastTo(right, target));
                }
            }

            // Direct lookup already accepts null for reference parameters. Retyping
            // it as the other operand would hide a literal null from the unboxing check.
            CastOperation cast = right == SNull.instance ? null : SType.implicitCastTo(right, left);
            if (cast != null) {
                operation = resolveDirectBinaryOperation(left, operator, left);
                if (operation != null) {
                    return new BinaryOperationResolveResult(null, operation, cast);
                }
            }

            // try implicit cast left to right
            if (allowLeftCast && left != SNull.instance) {
                cast = SType.implicitCastTo(left, right);
                if (cast != null) {
                    operation = resolveDirectBinaryOperation(right, operator, right);
                    if (operation != null) {
                        return new BinaryOperationResolveResult(cast, operation, null);
                    }
                }
            }

            // try all implicit casts on the left
            if (allowLeftCast) {
                for (CastOperation cast1 : left.getImplicitCasts()) {
                    operation = resolveDirectBinaryOperation(cast1.getDstType(), operator, right);
                    if (operation != null) {
                        return new BinaryOperationResolveResult(cast1, operation, null);
                    }
                }
            }

            // try all implicit casts on the right
            for (CastOperation cast1 : right.getImplicitCasts()) {
                operation = resolveDirectBinaryOperation(left, operator, cast1.getDstType());
                if (operation != null) {
                    return new BinaryOperationResolveResult(null, operation, cast1);
                }
            }
        }

        return null;
    }

    private @Nullable BinaryOperation resolveDirectBinaryOperation(SType left, BinaryOperator operator, SType right) {
        if (left == SUnknown.instance || right == SUnknown.instance) {
            return UndefinedBinaryOperation.instance;
        }

        // Built-in boxed operators unbox both operands except for ?? and null
        // comparisons. Extensions can still accept null as a reference.
        if ((left == SNull.instance && SBoxedType.of(right) != null) ||
                (right == SNull.instance && SBoxedType.of(left) != null)) {
            if (operator == BinaryOperator.EQUALS || operator == BinaryOperator.NOT_EQUALS) {
                return resolveDirectBinaryOperation(SJavaObject.instance, operator, SJavaObject.instance);
            }
            if (operator != BinaryOperator.NULL_COALESCING) {
                return resolveExtensionBinaryOperation(left, operator, right);
            }
        }

        for (BinaryOperation operation : left.getBinaryOperations()) {
            if (operation.getOperator() == operator && operation.getLeft().isCompatibleWith(left) && operation.getRight().isCompatibleWith(right)) {
                return operation;
            }
        }

        for (BinaryOperation operation : right.getBinaryOperations()) {
            if (operation.getOperator() == operator && operation.getLeft().isCompatibleWith(left) && operation.getRight().isCompatibleWith(right)) {
                return operation;
            }
        }

        return resolveExtensionBinaryOperation(left, operator, right);
    }

    private @Nullable BinaryOperation resolveExtensionBinaryOperation(SType left, BinaryOperator operator, SType right) {
        for (BinaryOperation operation : declarationTable.getExtensionBinaryOperations()) {
            if (operation.getOperator() == operator && operation.getLeft().isCompatibleWith(left) && operation.getRight().isCompatibleWith(right)) {
                return operation;
            }
        }

        return null;
    }

    private BoundExpressionNode bindCollectionExpression(CollectionExpressionNode collection, @Nullable SType expected) {
        if (expected != null && expected.getInputType() instanceof SArrayType array && !array.isSyntheticType()) {
            SArrayType creation = array.getCreationType();
            if (creation != null) {
                List<BoundExpressionNode> items = collection.list.getNodes().stream()
                        .map(item -> bindAndConvert(item, creation.getElementsType())).toList();
                return new BoundCollectionExpressionNode(collection, creation, items);
            }
        }
        if (expected == SUnknown.instance) {
            targetDependentReturn = true;
        }
        if (collection.list.size() == 0) {
            return new BoundEmptyCollectionExpressionNode(collection);
        }
        List<BoundExpressionNode> items = collection.list.getNodes().stream()
                .map(item -> bindExpression(item, expected == SUnknown.instance ? expected : null)).toList();
        SType type = items.getFirst().type;
        for (int i = 1; i < items.size(); i++) {
            if (!items.get(i).type.equals(type)) {
                addDiagnostic(BinderErrors.CannotInferCollectionExpressionTypes, collection.list.getNodeAt(i), type, i, items.get(i).type);
                // A failed trial must not fix a generic parameter to the
                // first element's type before a destination can be tried.
                return new BoundCollectionExpressionNode(collection, SUnknown.instance, items);
            }
        }
        if (type == SVoidType.instance || type.isSyntheticType() && JavaTypeResolver.elementType(type) != SUnknown.instance) {
            addDiagnostic(BinderErrors.CannotInferCollectionElementType, collection, type);
            return new BoundCollectionExpressionNode(collection, SUnknown.instance, items);
        }

        return new BoundCollectionExpressionNode(collection, new SArrayType(type), items);
    }

    private BoundExpressionNode bindMemberAccessExpression(MemberAccessExpressionNode expression, boolean invocationContext) {
        BoundExpressionNode callee = bindExpressionOrStaticRef(expression.callee);
        if (expression.isStaticAccess() && callee.type != SUnknown.instance && !(callee.type instanceof SStaticTypeReference)) {
            addDiagnostic(BinderErrors.StaticAccessRequiresType, expression.operator);
        } else if (callee.type == SNull.instance) {
            addDiagnostic(BinderErrors.CannotAccessNullMembers, expression.operator);
        } else if (callee.type != SUnknown.instance && !expression.name.value.isEmpty()) {
            BoundExpressionNode member = tryBindMemberAccess(expression, callee, invocationContext);
            if (member != null) {
                return member;
            }
            addDiagnostic(BinderErrors.MemberDoesNotExist, expression.name, callee.type.toString(), expression.name.value);
        }

        return new BoundPropertyAccessExpressionNode(
                expression,
                callee,
                new BoundPropertyNode(expression.name, UnknownPropertyReference.instance),
                new BoundPropertyTarget(UnknownPropertyReference.instance, getPropertyAccess(expression)));
    }

    private @Nullable BoundExpressionNode tryBindMemberAccess(
            MemberAccessExpressionNode expression,
            BoundExpressionNode callee,
            boolean invocationContext
    ) {
        boolean isStatic = callee.type instanceof SStaticTypeReference;
        SType type = isStatic ? ((SStaticTypeReference) callee.type).getUnderlying() : callee.type.capture();
        BoundPropertyTarget.AccessStrategy propertyAccess = getPropertyAccess(expression);
        PropertyReference property = MemberLookup.getProperties(type).stream()
                .filter(p -> p.isStatic() == isStatic)
                .filter(p -> p.getName().equals(expression.name.value))
                .filter(p -> isPropertyAccessibleForLookup(p, type, propertyAccess))
                .findFirst()
                .orElse(null);

        if (invocationContext || property == null) {
            BoundCallTarget.AccessStrategy methodAccess = expression.isPrivate()
                    ? BoundCallTarget.AccessStrategy.METHOD_HANDLE
                    : BoundCallTarget.AccessStrategy.DIRECT;
            Stream<MethodReference> methods = isStatic
                    ? MemberLookup.getMethods(type).stream()
                            .filter(MethodReference::isStatic)
                            .filter(m -> isMethodAccessibleForLookup(m, type, methodAccess))
                    : getInstanceMethodsWithExtensions(type, methodAccess).stream();
            List<MethodReference> candidates = methods
                    .filter(m -> m.getName().equals(expression.name.value))
                    .filter(m -> !(m instanceof NativeMethodReference ref) || context.isMethodVisible(ref.getUnderlying()))
                    .toList();
            if (!candidates.isEmpty()) {
                return new BoundMethodGroupExpressionNode(
                        expression,
                        callee,
                        candidates,
                        new BoundUnresolvedMethodNode(expression.name),
                        methodAccess);
            }
        }

        if (property == null) {
            return null;
        }

        verifyPropertyAccessible(property, expression.name, propertyAccess);
        return new BoundPropertyAccessExpressionNode(
                expression,
                callee,
                new BoundPropertyNode(expression.name, property),
                new BoundPropertyTarget(property, propertyAccess));
    }

    private BoundPropertyTarget.AccessStrategy getPropertyAccess(MemberAccessExpressionNode expression) {
        return expression.isPrivate()
                ? BoundPropertyTarget.AccessStrategy.VAR_HANDLE
                : BoundPropertyTarget.AccessStrategy.DIRECT;
    }

    private void verifyPropertyAccessible(
            PropertyReference propertyRef,
            Locatable locatable,
            BoundPropertyTarget.AccessStrategy access
    ) {
        if (access != BoundPropertyTarget.AccessStrategy.VAR_HANDLE) {
            return;
        }

        if (propertyRef instanceof FieldPropertyReference fieldPropertyRef) {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            try {
                MethodHandles.privateLookupIn(fieldPropertyRef.getUnderlyingField().getDeclaringClass(), lookup);
            } catch (IllegalAccessException | SecurityException e) {
                addDiagnostic(BinderErrors.PrivateAccessDenied, locatable, e.toString());
            }
        }
    }

    private void verifyMethodAccessible(
            MethodReference methodRef,
            Locatable locatable,
            BoundCallTarget.AccessStrategy access
    ) {
        // Validate use only on the final binding of a selected overload.
        if (inferredReturns != null) {
            return;
        }
        if (methodRef instanceof NativeMethodReference nativeMethodRef) {
            MethodUsagePolicy policy = parameters.getMethodUsagePolicy();
            if (policy != null) {
                policy.validate(nativeMethodRef.getUnderlying())
                        .ifPresent(message -> addDiagnostic(BinderErrors.MethodUsageNotAllowed, locatable, message));
            }
        }

        if (access == BoundCallTarget.AccessStrategy.METHOD_HANDLE) {
            if (methodRef instanceof NativeMethodReference nativeMethodRef) {
                MethodHandles.Lookup lookup = MethodHandles.lookup();
                try {
                    MethodHandles.privateLookupIn(nativeMethodRef.getUnderlying().getDeclaringClass(), lookup);
                } catch (IllegalAccessException | SecurityException e) {
                    addDiagnostic(BinderErrors.PrivateAccessDenied, locatable, e.toString());
                }
            }
        }
    }

    private List<MethodReference> getInstanceMethodsWithExtensions(SType type, BoundCallTarget.AccessStrategy access) {
        List<MethodReference> methods = new ArrayList<>();
        for (MethodReference method : MemberLookup.getMethods(type)) {
            if (!method.isStatic() && isMethodAccessibleForLookup(method, type, access)) {
                methods.add(method);
            }
        }
        if (access == BoundCallTarget.AccessStrategy.DIRECT) {
            declarationTable.appendExtensionMethods(type, methods);
        }
        return methods;
    }

    private boolean isPropertyAccessibleForLookup(
            PropertyReference property,
            SType receiverType,
            BoundPropertyTarget.AccessStrategy access
    ) {
        if (access == BoundPropertyTarget.AccessStrategy.VAR_HANDLE) {
            return property instanceof FieldPropertyReference && property.getVisibility() != Visibility.PUBLIC;
        }
        if (property.getVisibility() == Visibility.PUBLIC) {
            return true;
        }
        SType ownerType;
        if (property instanceof FieldPropertyReference field) {
            ownerType = SType.fromJavaType(field.getUnderlyingField().getDeclaringClass());
        } else if (property instanceof DeclaredFieldReference field) {
            ownerType = field.getOwner();
        } else {
            return false;
        }
        if (property.getVisibility() == Visibility.PRIVATE) {
            return isPrivateDeclaredMemberAccessible(ownerType);
        }
        return property.getVisibility() == Visibility.PROTECTED &&
                isProtectedMemberAccessible(ownerType, receiverType, property.isStatic());
    }

    private boolean isMethodAccessibleForLookup(
            MethodReference method,
            SType receiverType,
            BoundCallTarget.AccessStrategy access
    ) {
        if (access == BoundCallTarget.AccessStrategy.METHOD_HANDLE) {
            return method instanceof NativeMethodReference && method.getVisibility() != Visibility.PUBLIC;
        }
        if (method.getVisibility() == Visibility.PUBLIC) {
            return true;
        }
        if (method.getVisibility() == Visibility.PRIVATE) {
            return method instanceof DeclaredMethodReference && isPrivateDeclaredMemberAccessible(method.getOwner());
        }
        return isProtectedMemberAccessible(method.getOwner(), receiverType, method.isStatic());
    }

    private boolean isPrivateDeclaredMemberAccessible(SType ownerType) {
        SDeclaredType currentType = context.getMemberAccessClassType();
        return currentType != null && currentType.equals(ownerType);
    }

    private boolean isConstructorAccessibleForObjectCreation(ConstructorReference constructor) {
        return constructor.getVisibility() == Visibility.PUBLIC ||
                constructor instanceof DeclaredConstructorReference &&
                        isPrivateDeclaredMemberAccessible(constructor.getOwner());
    }

    private boolean isConstructorAccessibleFromSubclass(ConstructorReference constructor) {
        return constructor.getVisibility() != Visibility.PRIVATE;
    }

    private boolean isProtectedMemberAccessible(SType ownerType, SType receiverType, boolean isStatic) {
        SDeclaredType currentType = context.getMemberAccessClassType();
        if (currentType == null) {
            return false;
        }

        if (!currentType.isInstanceOf(ownerType)) {
            return false;
        }

        return isStatic || currentType.isAssignableFrom(receiverType);
    }

    private BoundRefArgumentExpressionNode bindRefArgumentExpression(RefArgumentExpressionNode expression) {
        BoundExpressionNode boundExpressionNode = bindNameExpression(expression.name, false);
        if (boundExpressionNode.getNodeType() != BoundNodeType.NAME_EXPRESSION) {
            addDiagnostic(BinderErrors.InvalidRefExpression, expression);
            // Keep the declaration reachable for go-to-definition even on an invalid argument.
            SymbolRef symbol = getSymbol(expression.name.value);
            return createInvalidRefArgumentExpression(
                    expression,
                    new BoundNameExpressionNode(expression.name, symbol != null ? symbol : new InvalidSymbolRef(), SUnknown.instance));
        }

        BoundNameExpressionNode name = (BoundNameExpressionNode) boundExpressionNode;

        if (boundExpressionNode.type == SUnknown.instance) {
            return createInvalidRefArgumentExpression(expression, name);
        } else {
            SByReference type = boundExpressionNode.type.getReferenceType();
            if (type == null) {
                addDiagnostic(BinderErrors.RefTypeNotSupported, expression, boundExpressionNode.type);
                return createInvalidRefArgumentExpression(expression, name);
            }
            LocalVariable holder = inferredReturns == null ?
                    context.addLocalVariable(null, type, null).asLocalVariable() :
                    new LocalVariable(type);
            return new BoundRefArgumentExpressionNode(expression, name, holder, type);
        }
    }

    private BoundRefArgumentExpressionNode createInvalidRefArgumentExpression(RefArgumentExpressionNode expression, BoundNameExpressionNode name) {
        return new BoundRefArgumentExpressionNode(
                expression,
                name,
                new LocalVariable("", SUnknown.instance, TextRange.MISSING),
                SUnknown.instance);
    }

    private BoundIndexExpressionNode bindIndexExpression(IndexExpressionNode indexExpression) {
        BoundExpressionNode callee = bindExpression(indexExpression.callee);
        BoundExpressionNode index = bindExpression(indexExpression.index);

        IndexOperation operation = null;
        List<IndexOperation> operations = callee.type.capture().getIndexOperations();
        for (IndexOperation o : operations) {
            if (o.indexType.equals(index.type)) {
                operation = o;
                break;
            }
        }

        if (operation == null) {
            for (IndexOperation o : operations) {
                if (index.type.isInstanceOf(o.indexType)) {
                    operation = o;
                    break;
                }
            }
        }

        if (operation == null) {
            for (IndexOperation o : operations) {
                CastOperation cast = SType.implicitCastTo(index.type, o.indexType);
                if (cast != null) {
                    operation = o;
                    index = new BoundImplicitCastExpressionNode(index, cast, index.getRange());
                    break;
                }
            }
        }

        // TODO: canGet/canSet

        if (operation == null) {
            operation = UndefinedIndexOperation.instance;
            addDiagnostic(
                    BinderErrors.CannotApplyIndex,
                    indexExpression,
                    callee.type.toString());
        }

        return new BoundIndexExpressionNode(indexExpression, callee, index, operation);
    }

    private BoundExpressionNode bindLambdaExpression(LambdaExpressionNode expression) {
        LambdaAnalyzer analyzer = new LambdaAnalyzer();
        boolean canBeAction = analyzer.canBeAction(expression);
        boolean canBeFunction = analyzer.canBeFunction(expression);

        // these parameters are needed for completion, they don't participate in anything else
        List<BoundParameterNode> parameters = new ArrayList<>();
        for (NameExpressionNode name : expression.parameters.getNodes()) {
            LocalParameter parameter = new LocalParameter(name.value, SUnknown.instance, name.getRange());
            SymbolRef symbolRef = new MutableSymbolRef(parameter);
            BoundNameExpressionNode boundName = new BoundNameExpressionNode(name, symbolRef);
            parameters.add(new BoundParameterNode(boundName, SUnknown.instance, name.getRange()));
        }

        return new BoundUnconvertedLambdaExpressionNode(
                expression,
                parameters,
                new SUnconvertedLambda(canBeAction, canBeFunction, expression.parameters.size()),
                expression.getRange());
    }

    private BoundAwaitExpressionNode bindAwaitExpression(AwaitExpressionNode node) {
        if (!context.isAsync()) {
            addDiagnostic(BinderErrors.AwaitInNonAsyncContext, node.keyword);
        }

        BoundExpressionNode expression = bindExpression(node.expression);
        if (expression.type == SUnknown.instance) {
            return new BoundAwaitExpressionNode(node, expression, SUnknown.instance);
        }
        SFuture future = switch (expression.type) {
            case SFuture type -> type;
            case SClassType type -> type.asFuture();
            default -> null;
        };
        if (future != null) {
            return new BoundAwaitExpressionNode(node, expression, future.getUnderlying());
        } else {
            addDiagnostic(BinderErrors.CannotAwaitNonFuture, expression);
            return new BoundAwaitExpressionNode(node, expression, SUnknown.instance);
        }
    }

    private BoundInvalidMetaExpressionNode bindInvalidMetaExpression(InvalidMetaExpressionNode expression) {
        return new BoundInvalidMetaExpressionNode(expression);
    }

    private BoundMetaCastExpressionNode bindMetaCastExpression(MetaCastExpressionNode meta) {
        BoundExpressionNode expression = bindRuntimeOperand(meta.expression, BinderErrors.VoidCastInput);
        BoundTypeNode type = bindType(meta.type);
        return new BoundMetaCastExpressionNode(meta, expression, type);
    }

    private BoundMetaTypeExpressionNode bindMetaTypeExpression(MetaTypeExpressionNode meta) {
        BoundTypeNode type = bindType(meta.type);
        return new BoundMetaTypeExpressionNode(meta, type);
    }

    private BoundMetaTypeOfExpressionNode bindMetaTypeOfExpression(MetaTypeOfExpressionNode meta) {
        BoundExpressionNode expression = bindRuntimeOperand(meta.expression, BinderErrors.VoidTypeOfInput);
        return new BoundMetaTypeOfExpressionNode(meta, expression);
    }

    private BoundThrowExpressionNode bindThrowExpression(ThrowExpressionNode throwExpression) {
        BoundExpressionNode expression = bindExpression(throwExpression.expression);
        SType throwable = SType.fromJavaType(Throwable.class);
        if (!expression.type.isInstanceOf(throwable)) {
            addDiagnostic(BinderErrors.ThrowInvalidType, expression, throwable, expression.type);
        }

        return new BoundThrowExpressionNode(throwExpression, expression);
    }

    private BoundInvalidExpressionNode bindInvalidExpression(InvalidExpressionNode expression) {
        return new BoundInvalidExpressionNode(expression, List.of(), List.of(), expression.getRange());
    }

    private BoundExpressionNode convert(BoundExpressionNode expression, SType type) {
        ConversionInfo info = getConversionInfo(expression, type);
        if (info == null) {
            addDiagnostic(
                    BinderErrors.CannotImplicitlyConvert,
                    expression,
                    expression.type.toString(), type.toString());
            return expression;
        }

        return convert(info, expression, type);
    }

    private BoundExpressionNode convert(ConversionInfo info, BoundExpressionNode expression, SType type) {
        type = type.getInputType();
        if (info.type() == ConversionType.IDENTITY) {
            return expression;
        }

        if (expression instanceof BoundParenthesizedExpressionNode group &&
                (expression.type instanceof SMethodGroup || expression.type instanceof SUnconvertedLambda)) {
            return new BoundParenthesizedExpressionNode(group.syntaxNode, convert(info, group.inner, type));
        }
        if (expression instanceof BoundConditionalExpressionNode conditional && info.branches() != null) {
            return new BoundConditionalExpressionNode(conditional.syntaxNode, conditional.condition,
                    convert(info.branches().whenTrue(), conditional.whenTrue, type),
                    convert(info.branches().whenFalse(), conditional.whenFalse, type), type, conditional.getRange());
        }

        if (info.type() == ConversionType.EMPTY_ARRAY) {
            return new BoundCollectionExpressionNode((BoundEmptyCollectionExpressionNode) expression, ((SArrayType) type).getCreationType());
        }

        if (info.type() == ConversionType.LAMBDA_BINDING_TO_FUNCTION) {
            return bindUnconvertedLambda((BoundUnconvertedLambdaExpressionNode) expression, (SFunction) type);
        }

        if (info.type() == ConversionType.LAMBDA_BINDING_TO_CLASS) {
            SFunctionalInterface funcType = getFunctionalInterface(type);
            if (funcType == null) {
                throw new InternalException();
            }
            BoundExpressionNode inner = bindUnconvertedLambda((BoundUnconvertedLambdaExpressionNode) expression, funcType);
            return new BoundImplicitCastExpressionNode(inner, new NoOpCastOperation(funcType, type), expression.getRange());
        }

        if (expression instanceof BoundMethodGroupExpressionNode group && info.method() != null) {
            verifyMethodAccessible(info.method(), group.method, group.access);
        }
        return new BoundConversionNode(expression, info, type, expression.getRange());
    }

    private boolean hasIdentityConversion(BoundExpressionNode expression, SType source, SType type) {
        if (source.isInstanceOf(type)) {
            return true;
        }
        // A callback can return its own parameter even when reading it
        // exposes only the upper bound of an otherwise unknown type.
        expression = unwrapParentheses(expression);
        return expression instanceof BoundNameExpressionNode && expression.getWriteType() == type;
    }

    private @Nullable ConversionInfo getConversionInfo(BoundExpressionNode expression, SType type) {
        return getConversionInfo(expression, expression.type, type);
    }

    private @Nullable ConversionInfo getConversionInfo(BoundExpressionNode expression, SType source, SType type) {
        if (hasIdentityConversion(expression, source, type)) {
            return new ConversionInfo(ConversionType.IDENTITY);
        }

        type = type.getInputType();
        CastOperation operation = SType.implicitCastTo(source, type);
        if (operation != null) {
            return new ConversionInfo(ConversionType.IMPLICIT_CAST, operation);
        }

        if (expression.getNodeType() == BoundNodeType.EMPTY_COLLECTION_EXPRESSION) {
            if (type instanceof SArrayType array && array.getCreationType() != null) {
                return new ConversionInfo(ConversionType.EMPTY_ARRAY);
            } else {
                return null;
            }
        }

        if (expression.getNodeType() == BoundNodeType.UNCONVERTED_LAMBDA) {
            SUnconvertedLambda lambdaType = (SUnconvertedLambda) expression.type;
            if (type instanceof SClassType && getFunctionalInterface(type) instanceof SFunctionalInterface funcInterface) {
                ConversionInfo info = getConversionInfo(expression, funcInterface);
                if (info != null) {
                    return new ConversionInfo(ConversionType.LAMBDA_BINDING_TO_CLASS);
                } else {
                    return null;
                }
            }
            if (type instanceof SFunction function) {
                if (function.getReturnType() == SVoidType.instance && !lambdaType.canBeAction()) {
                    return null;
                }
                if (function.getReturnType() != SVoidType.instance && !lambdaType.canBeFunction()) {
                    return null;
                }
                if (function.getParameters().size() != lambdaType.getParametersCount()) {
                    return null;
                }
                return new ConversionInfo(ConversionType.LAMBDA_BINDING_TO_FUNCTION);
            }
            return null;
        }

        if (expression.getNodeType() == BoundNodeType.FUNCTION_GROUP) {
            BoundFunctionGroupExpressionNode functionGroupExpressionNode = (BoundFunctionGroupExpressionNode) expression;
            SFunctionalInterface functionalInterface = getFunctionalInterface(type);
            if (functionalInterface != null) {
                for (Function candidate : functionGroupExpressionNode.candidates) {
                    if (candidate.getFunctionType().signatureMatchesWithBoxing(functionalInterface)) {
                        return new ConversionInfo(ConversionType.FUNCTION_TO_INTERFACE, candidate);
                    }
                }
            }
            if (type instanceof SGenericFunction genericFunction) {
                for (Function candidate : functionGroupExpressionNode.candidates) {
                    if (candidate.getFunctionType().signatureMatchesWithBoxing(genericFunction)) {
                        return new ConversionInfo(ConversionType.FUNCTION_TO_GENERIC, candidate);
                    }
                }
            }
            return null;
        }

        if (expression instanceof BoundParenthesizedExpressionNode parenthesized &&
                (source instanceof SMethodGroup || source instanceof SUnconvertedLambda)) {
            return getConversionInfo(parenthesized.inner, source, type);
        }
        if (expression instanceof BoundConditionalExpressionNode conditional && source instanceof SMethodGroup) {
            ConversionInfo whenTrue = getConversionInfo(conditional.whenTrue, type);
            ConversionInfo whenFalse = getConversionInfo(conditional.whenFalse, type);
            return whenTrue == null || whenFalse == null ? null : new ConversionInfo(whenTrue, whenFalse);
        }
        if (expression instanceof BoundMethodGroupExpressionNode group) {
            SFunction target = type instanceof SGenericFunction function ? function : getFunctionalInterface(type);
            if (target != null) {
                MethodReference method = resolveMethodReference(group, target.getParameterTypes(), target.getReturnType());
                if (method != null) {
                    return new ConversionInfo(target instanceof SGenericFunction ?
                            ConversionType.METHOD_GROUP_TO_GENERIC : ConversionType.METHOD_GROUP_TO_INTERFACE, method);
                }
            }
        }

        return null;
    }

    private BoundExpressionNode convertMethodReference(BoundExpressionNode expression, SType expected) {
        if (expression.type instanceof SMethodGroup) {
            var conversion = getConversionInfo(expression, expected);
            if (conversion != null) {
                return convert(conversion, expression, expected);
            }
        }
        return expression;
    }

    private @Nullable MethodReference resolveMethodReference(
            BoundMethodGroupExpressionNode group, List<SType> inputs, @Nullable SType output
    ) {
        // Conversion can be probed for several outer overloads. Specialize
        // each candidate locally and validate access only in convert().
        List<NativeMethodReference> matches = new ArrayList<>();
        int bestCost = Integer.MAX_VALUE;
        for (MethodReference method : group.candidates) {
            if (!(method instanceof NativeMethodReference java)) {
                if (matches.isEmpty() && method.referenceBoxingCount(inputs, output) >= 0) {
                    return method;
                }
                continue;
            }
            if (java.getUnderlying().getParameterCount() != inputs.size()) {
                continue;
            }
            if (java.getUnderlying().getTypeParameters().length > 0) {
                var candidate = java.infer(inputs, output, (index, target) -> List.of());
                if (candidate.violation() != null) {
                    continue;
                }
                java = candidate.method();
            }
            int cost = java.referenceBoxingCount(inputs, output);
            if (cost < 0 || cost > bestCost) {
                continue;
            }
            if (cost < bestCost) {
                matches.clear();
                bestCost = cost;
            }
            matches.add(java);
        }
        // Every candidate has to work for the same callback. If two
        // unrelated declarations fit, reflection order cannot decide.
        for (var candidate : matches) {
            if (matches.stream().allMatch(other -> other == candidate || isMoreSpecific(candidate, other))) {
                return candidate;
            }
        }
        return null;
    }

    private @Nullable SFunctionalInterface getFunctionalInterface(SType type) {
        if (type instanceof SFunctionalInterface functionalInterface) {
            return functionalInterface;
        }

        if (type instanceof SClassType) {
            SFunction callableType = type.getCallableType();
            if (callableType instanceof SFunctionalInterface functionalInterface) {
                return functionalInterface;
            }
        }

        return null;
    }

    private ExpressionPair tryCastToCommon(BoundExpressionNode expression1, BoundExpressionNode expression2, @Nullable SType expected) {
        if (expression1.type.equals(expression2.type)) {
            return new ExpressionPair(expression1, expression2);
        }

        // Unboxing the first branch would make nullability depend on branch order.
        SType boxed = commonBoxedType(expression1.type, expression2.type);
        if (boxed != null) {
            return new ExpressionPair(asWrapper(expression1, boxed), asWrapper(expression2, boxed));
        }

        CastOperation operation1 = SType.implicitCastTo(expression1.type, expression2.type);
        if (operation1 != null) {
            expression1 = new BoundImplicitCastExpressionNode(expression1, operation1, expression1.getRange());
            return new ExpressionPair(expression1, expression2);
        }

        CastOperation operation2 = SType.implicitCastTo(expression2.type, expression1.type);
        if (operation2 != null) {
            expression2 = new BoundImplicitCastExpressionNode(expression2, operation2, expression2.getRange());
            return new ExpressionPair(expression1, expression2);
        }

        // Sibling reference types can share the declared destination
        // without either branch being assignable to the other.
        if (expected != null && expression1.type.isInstanceOf(expected) && expression2.type.isInstanceOf(expected)) {
            return new ExpressionPair(
                    new BoundImplicitCastExpressionNode(expression1, new NoOpCastOperation(expression1.type, expected), expression1.getRange()),
                    new BoundImplicitCastExpressionNode(expression2, new NoOpCastOperation(expression2.type, expected), expression2.getRange()));
        }

        expression1 = new BoundImplicitCastExpressionNode(expression1, UndefinedCastOperation.instance, expression1.getRange());
        expression2 = new BoundImplicitCastExpressionNode(expression2, UndefinedCastOperation.instance, expression2.getRange());
        return new ExpressionPair(false, expression1, expression2);
    }

    private @Nullable SType commonBoxedType(SType left, SType right) {
        if (left instanceof SValueType && right instanceof SValueType) {
            return null;
        }
        SBoxedType a = left instanceof SValueType value ? value.getBoxed() : SBoxedType.of(left);
        SBoxedType b = right instanceof SValueType value ? value.getBoxed() : SBoxedType.of(right);
        if (a == null || b == null) {
            return null;
        }
        if (a == b) {
            // Prefer the explicitly named wrapper so Java members remain accessible.
            return left instanceof SClassType ? left : right instanceof SClassType ? right : a;
        }
        if (SType.implicitCastTo(a, b) != null) {
            return right instanceof SValueType ? b : right;
        }
        if (SType.implicitCastTo(b, a) != null) {
            return left instanceof SValueType ? a : left;
        }
        return null;
    }

    private BoundExpressionNode asWrapper(BoundExpressionNode expression, SType target) {
        if (!expression.type.equals(target) && expression.type.isInstanceOf(target)) {
            return new BoundImplicitCastExpressionNode(expression, new NoOpCastOperation(expression.type, target), expression.getRange());
        }
        return convert(expression, target);
    }

    private BoundTypeNode bindRuntimeType(TypeNode syntax) {
        BoundTypeNode node = bindType(syntax);
        if (isParameterized(node.type)) {
            addDiagnostic(BinderErrors.ErasedTypeCheck, node, node.type);
        }
        return node;
    }

    private void checkArrayCreation(BoundTypeNode node) {
        if (isParameterized(node.type)) {
            addDiagnostic(BinderErrors.GenericArrayCreation, node, node.type);
        }
    }

    private boolean isParameterized(SType type) {
        return switch (JavaTypeResolver.elementType(type)) {
            case SClassType clazz -> clazz.getSignature() != null;
            case SCustomType custom -> custom.javaType().getSignature() != null;
            default -> false;
        };
    }

    private BoundTypeNode bindType(TypeNode type) {
        return switch (type.getNodeType()) {
            case INVALID_TYPE -> {
                InvalidTypeNode invalid = (InvalidTypeNode) type;
                yield new BoundInvalidTypeNode(invalid);
            }

            case VOID_TYPE -> {
                VoidTypeNode voidTypeNode = (VoidTypeNode) type;
                yield new BoundVoidTypeNode(voidTypeNode);
            }

            case PREDEFINED_TYPE -> {
                PredefinedTypeNode predefined = (PredefinedTypeNode) type;
                yield new BoundPredefinedTypeNode(predefined, switch (predefined.type) {
                    case BOOLEAN -> SBoolean.instance;
                    case INT8 -> SInt8.instance;
                    case INT16 -> SInt16.instance;
                    case INT -> SInt.instance;
                    case INT64 -> SInt64.instance;
                    case FLOAT32 -> SFloat32.instance;
                    case FLOAT -> SFloat.instance;
                    case STRING -> SString.instance;
                    case CHAR -> SChar.instance;
                });
            }

            case CUSTOM_TYPE -> {
                CustomTypeNode custom = (CustomTypeNode) type;
                SymbolRef symbolRef = getSymbol(custom.value);
                if (symbolRef != null) {
                    if (symbolRef.get() instanceof ClassSymbol) {
                        yield new BoundDeclaredClassTypeNode(custom, symbolRef);
                    } if (symbolRef.get() instanceof TypeAliasSymbol) {
                        yield new BoundAliasedTypeNode(custom, symbolRef);
                    } else {
                        addDiagnostic(BinderErrors.IdentifierIsNotType, type, custom.value);
                        yield new BoundInvalidTypeNode(custom);
                    }
                }

                BoundCustomTypeNode resolved = javaTypes.resolve(custom);
                if (resolved != null) {
                    yield resolved;
                }
                addDiagnostic(BinderErrors.TypeNotDefined, type, custom.value);
                yield new BoundInvalidTypeNode(custom);
            }

            case PARAMETERIZED_TYPE -> {
                ParameterizedTypeNode node = (ParameterizedTypeNode) type;
                BoundTypeNode base = bindType(node.base);
                List<BoundTypeNode> arguments = node.arguments.getNodes().stream().map(this::bindType).toList();
                yield new BoundParameterizedTypeNode(node, base, arguments, javaTypes.parameterize(node, base, arguments));
            }

            case ARRAY_TYPE -> {
                ArrayTypeNode array = (ArrayTypeNode) type;
                BoundTypeNode underlying = bindType(array.underlying);
                yield new BoundArrayTypeNode(array, underlying);
            }

            case REF_TYPE -> {
                RefTypeNode ref = (RefTypeNode) type;
                BoundTypeNode underlying = bindType(ref.underlying);
                yield new BoundRefTypeNode(ref, underlying, underlying.type.getReferenceType());
            }

            case JAVA_TYPE -> {
                JavaTypeNode java = (JavaTypeNode) type;
                yield new BoundJavaTypeNode(java, javaTypes.resolve(java));
            }

            case PARENTHESIZED_TYPE -> {
                ParenthesizedTypeNode group = (ParenthesizedTypeNode) type;
                yield new BoundParenthesizedTypeNode(group, bindType(group.inner));
            }

            case FUNCTION_TYPE -> {
                FunctionTypeNode functionTypeNode = (FunctionTypeNode) type;
                BoundTypeNode returnTypeNode = bindType(functionTypeNode.returnTypeNode);
                List<BoundTypeNode> parameterTypeNodes = functionTypeNode.parameters.getNodes().stream().map(p -> bindType(p.type)).toList();
                SGenericFunction functionType = context.getGenericFunction(returnTypeNode.type, parameterTypeNodes.stream().map(node -> node.type).toArray(SType[]::new));
                yield new BoundFunctionTypeNode(
                        functionTypeNode,
                        parameterTypeNodes,
                        returnTypeNode,
                        functionType);
            }

            case LET_TYPE -> {
                addDiagnostic(BinderErrors.LetInvalidContext, type);
                yield new BoundInvalidTypeNode((LetTypeNode) type);
            }

            default -> throw new InternalException();
        };
    }

    private BoundReturnStatementNode rewriteAsReturnStatement(ExpressionStatementNode expressionStatement, SType returnType) {
        BoundExpressionNode expression = bindExpressionOrThrow(expressionStatement.expression, returnType);
        BoundExpressionNode converted = convertReturn(expression, returnType);
        Token semicolon = expressionStatement.semicolon;
        if (semicolon == null) {
            semicolon = new Token(TokenType.SEMICOLON, expression.getRange().getEnd());
        }
        ReturnStatementNode syntaxNode = new ReturnStatementNode(
                new Token(TokenType.RETURN, expression.getRange().getStart()),
                new InvalidExpressionNode(expression.getRange().getStart()),
                semicolon);
        return new BoundReturnStatementNode(syntaxNode, converted, expressionStatement.getRange());
    }

    private String formatArgumentTypes(BoundArgumentsListNode argumentsListNode) {
        List<String> types = argumentsListNode.arguments.stream().map(a -> a.type.toString()).toList();
        return String.join(", ", types);
    }

    private <T extends Invocable> String formatCandidates(List<T> candidates) {
        if (candidates.isEmpty()) {
            return "No candidates";
        } else {
            List<String> lines = candidates.stream()
                    .sorted(Invocable.SORT_ORDER)
                    .map(Invocable::toDiagnosticsString)
                    .toList();
            return "Candidates:\n" + String.join("\n", lines);
        }
    }

    private void buildDeclarationTable(CompilationUnitNode unit) {
        // process classes
        for (CompilationUnitMemberNode member : unit.members.members) {
            if (member.is(ParserNodeType.CLASS_DECLARATION)) {
                buildClassDeclaration((ClassNode) member);
            }
        }

        // Register every alias before resolving forward references.
        LinkedHashMap<TypeAliasSymbol, TypeAliasNode> aliases = new LinkedHashMap<>();
        for (CompilationUnitMemberNode member : unit.members.members) {
            if (member instanceof TypeAliasNode alias) {
                aliases.put(buildTypeAliasDeclaration(alias), alias);
            }
        }

        for (CompilationUnitMemberNode member : unit.members.members) {
            if (member instanceof ImportNode node) {
                imports.put(node, javaTypes.bindImport(node, declarationTable));
            }
        }
        resolveTypeAliases(aliases);

        // process inheritance
        declarationTable.forEachClassDeclaration((classNode, classDeclaration) -> {
            boolean hasBaseClass = false;
            for (TypeNode baseTypeSyntaxNode : classNode.baseTypeNodes.getNodes()) {
                BoundTypeNode baseTypeNode = bindType(baseTypeSyntaxNode);
                classDeclaration.addBaseTypeNode(baseTypeNode);

                SType baseType = baseTypeNode.type;
                if (baseType == SUnknown.instance) {
                    continue;
                }

                if (baseType.isInterface()) {
                    if (classDeclaration.getDeclaredType().getInterfaces().stream().anyMatch(baseType::hasSameErasure)) {
                        addDiagnostic(BinderErrors.DuplicateInterface, baseTypeNode, baseType);
                    } else {
                        classDeclaration.addInterface(baseTypeNode);
                    }
                    continue;
                }

                if (hasBaseClass) {
                    addDiagnostic(BinderErrors.MultipleBaseClasses, baseTypeSyntaxNode);
                    continue;
                }

                hasBaseClass = true;
                classDeclaration.setBaseType(baseTypeNode);
                if (baseType.isInstanceOf(classDeclaration.getDeclaredType())) {
                    classDeclaration.getDeclaredType().clearBaseType();
                    addDiagnostic(BinderErrors.ClassCircularInheritance, baseTypeSyntaxNode);
                }
            }
        });

        // process extensions
        for (CompilationUnitMemberNode member : unit.members.members) {
            if (member.is(ParserNodeType.EXTENSION_DECLARATION)) {
                buildExtensionDeclaration((ExtensionNode) member);
            }
        }

        // process static variables and functions
        for (CompilationUnitMemberNode member : unit.members.members) {
            switch (member.getNodeType()) {
                case CLASS_DECLARATION, EXTENSION_DECLARATION, IMPORT, TYPE_ALIAS -> {}
                case STATIC_VARIABLE -> buildStaticFieldDeclaration((StaticVariableNode) member);
                case FUNCTION -> buildFunctionDeclaration((FunctionNode) member);
                default -> throw new InternalException();
            }
        }

        // process class members
        declarationTable.forEachClassBaseFirst((classNode, classDeclaration) -> {
            int previousErrors = diagnostics.size();
            for (ClassMemberNode classMember : classNode.members) {
                switch (classMember.getNodeType()) {
                    case CLASS_FIELD -> buildClassFieldDeclaration(classDeclaration, (ClassFieldNode) classMember);
                    case CLASS_CONSTRUCTOR -> buildClassConstructorDeclaration(classDeclaration, (ClassConstructorNode) classMember);
                    case CLASS_METHOD -> buildClassMethodDeclaration(classDeclaration, (ClassMethodNode) classMember);
                    case CLASS_OPERATOR_OVERLOAD -> buildClassOperatorOverloadDeclaration(classDeclaration, (ClassOperatorOverloadNode) classMember);
                    default -> throw new InternalException();
                }
            }
            validateInterfaceArguments(classNode, classDeclaration.getDeclaredType());
            if (diagnostics.size() == previousErrors) {
                classDeclaration.getDeclaredType().buildBridges(name ->
                        addDiagnostic(BinderErrors.InheritedMethodErasureClash, classNode.name, name));
            }
            validateInheritedMethods(classNode, classDeclaration);
        });

        // process extension methods
        declarationTable.forEachExtension((extensionNode, extensionDeclaration) -> {
            for (ClassMemberNode memberNode : extensionNode.members) {
                switch (memberNode.getNodeType()) {
                    case CLASS_METHOD -> buildExtensionMethodDeclaration(extensionDeclaration, (ClassMethodNode) memberNode);
                    case CLASS_OPERATOR_OVERLOAD -> buildExtensionOperatorOverloadDeclaration(extensionDeclaration, (ClassOperatorOverloadNode) memberNode);
                    default -> throw new InternalException();
                }
            }
        });
    }

    private void buildClassDeclaration(ClassNode classNode) {
        String name = classNode.name.value;
        if (!name.isEmpty() && declarationTable.hasSymbol(name)) {
            addDiagnostic(BinderErrors.SymbolAlreadyDeclared, classNode.name, name);
        }

        SDeclaredType declaredType = new SDeclaredType(name);
        ClassSymbol classSymbol = new ClassSymbol(name, declaredType, TextRange.combine(classNode.keyword, classNode.name));
        declarationTable.addClass(name, classNode, new ClassDeclaration(name, new ImmutableSymbolRef(classSymbol)));
    }

    private TypeAliasSymbol buildTypeAliasDeclaration(TypeAliasNode typeAliasNode) {
        String name = typeAliasNode.name.value;
        if (!name.isEmpty() && declarationTable.hasSymbol(name)) {
            addDiagnostic(BinderErrors.SymbolAlreadyDeclared, typeAliasNode.name, name);
        }

        TypeAliasSymbol symbol = new TypeAliasSymbol(name, TextRange.combine(typeAliasNode.keyword, typeAliasNode.name));
        declarationTable.addTypeAlias(name, typeAliasNode, new TypeAliasDeclaration(name, new ImmutableSymbolRef(symbol)));
        return symbol;
    }

    private void resolveTypeAliases(SequencedMap<TypeAliasSymbol, TypeAliasNode> unresolved) {
        // Walk dependencies depth first, keeping long chains of aliases off the Java call stack.
        LinkedHashMap<TypeAliasNode, Iterator<TypeAliasSymbol>> path = new LinkedHashMap<>();
        Set<TypeAliasNode> cyclic = new HashSet<>();
        while (!unresolved.isEmpty()) {
            if (path.isEmpty()) {
                TypeAliasNode root = unresolved.firstEntry().getValue();
                path.put(root, getAliasDependencies(root));
            }

            var entry = path.lastEntry();
            TypeAliasNode current = entry.getKey();
            Iterator<TypeAliasSymbol> dependencies = entry.getValue();
            if (dependencies.hasNext()) {
                TypeAliasNode dependency = unresolved.get(dependencies.next());
                if (dependency == null) {
                    continue;
                }
                if (path.containsKey(dependency)) {
                    markAliasCycle(path.sequencedKeySet().reversed(), dependency, cyclic);
                } else {
                    path.put(dependency, getAliasDependencies(dependency));
                }
                continue;
            }

            TypeAliasDeclaration declaration = declarationTable.getTypeAliasDeclaration(current);
            BoundSymbolNode name = new BoundSymbolNode(current.name, declaration.getSymbolRef());
            BoundTypeNode type = bindType(current.typeNode);
            if (!cyclic.contains(current)) {
                declaration.getSymbol().getAliasType().setUnderlying(type.type);
            }
            declaration.setBound(new BoundTypeAliasNode(current, name, type));
            unresolved.remove(declaration.getSymbol());
            path.pollLastEntry();
        }
    }

    private void markAliasCycle(SequencedSet<TypeAliasNode> path, TypeAliasNode dependency, Set<TypeAliasNode> cyclic) {
        if (!cyclic.contains(path.getFirst())) {
            addDiagnostic(BinderErrors.TypeAliasLoop, path.getFirst());
        }
        // Keep binding the syntax for editor features, but never build a recursive type.
        for (TypeAliasNode node : path) {
            if (cyclic.add(node)) {
                declarationTable.getTypeAliasDeclaration(node).getSymbol().getAliasType().setUnderlying(SUnknown.instance);
            }
            if (node == dependency) {
                break;
            }
        }
    }

    private Iterator<TypeAliasSymbol> getAliasDependencies(TypeAliasNode alias) {
        List<TypeAliasSymbol> dependencies = new ArrayList<>();
        collectAliasDependencies(alias.typeNode, dependencies);
        return dependencies.iterator();
    }

    private void collectAliasDependencies(ParserNode type, List<TypeAliasSymbol> dependencies) {
        if (type instanceof CustomTypeNode custom) {
            SymbolRef symbol = getSymbol(custom.value);
            if (symbol != null && symbol.get() instanceof TypeAliasSymbol alias) {
                dependencies.add(alias);
            }
        } else {
            for (Locatable child : type.getChildNodes()) {
                if (child instanceof ParserNode nested) {
                    collectAliasDependencies(nested, dependencies);
                }
            }
        }
    }

    private void buildExtensionDeclaration(ExtensionNode extensionNode) {
        BoundTypeNode boundTypeNode = bindType(extensionNode.typeNode);
        declarationTable.addExtension(extensionNode, new ExtensionDeclaration(boundTypeNode));
    }

    private void buildStaticFieldDeclaration(StaticVariableNode fieldNode) {
        String name = fieldNode.name.value;
        boolean hasError = false;
        if (!name.isEmpty() && declarationTable.hasSymbol(name)) {
            hasError = true;
            addDiagnostic(BinderErrors.SymbolAlreadyDeclared, fieldNode.name, name);
        }

        BoundTypeNode boundTypeNode = bindType(fieldNode.type);
        declarationTable.addStaticVariable(
                fieldNode,
                new StaticVariableDeclaration(name, boundTypeNode, hasError));
    }

    private void buildFunctionDeclaration(FunctionNode functionNode) {
        validateVisibilityModifierNotAllowed(functionNode.modifiers);
        String name = functionNode.name.value;

        FunctionGroupDeclaration groupDeclaration = null;

        boolean hasGroupError = false;
        if (!name.isEmpty()) {
            if (declarationTable.hasSymbol(name)) {
                groupDeclaration = declarationTable.getFunctionGroupDeclaration(name);
                if (groupDeclaration == null) {
                    hasGroupError = true;
                }
            }
        }

        if (hasGroupError) {
            addDiagnostic(BinderErrors.SymbolAlreadyDeclared, functionNode.name, name);
        }

        TextRange definition = TextRange.combine(functionNode.modifiers, functionNode.returnType);
        if (groupDeclaration == null) {
            groupDeclaration = new FunctionGroupDeclaration(name, new ImmutableSymbolRef(new FunctionGroup(name, definition)), hasGroupError);
            declarationTable.addFunctionGroup(groupDeclaration);
        }

        boolean isAsync = functionNode.modifiers.isAsync();
        BoundTypeNode returnTypeNode = bindType(functionNode.returnType);
        SType actualReturnType = isAsync ? SFuture.forScript(returnTypeNode.type) : returnTypeNode.type;
        BoundParameterListNode parameters = bindParameterList(functionNode.parameters);
        SStaticFunction functionType = new SStaticFunction(
                actualReturnType,
                parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));
        SymbolRef symbolRef = new ImmutableSymbolRef(new Function(name, functionType, definition));

        boolean hasFunctionError = false;
        for (Function overload : groupDeclaration.getFunctionGroup().getFunctions()) {
            if (overload.getFunctionType().hasSameErasedParameters(functionType)) {
                hasFunctionError = true;
                addDiagnostic(BinderErrors.FunctionAlreadyDeclared, functionNode.name);
                break;
            }
        }

        declarationTable.addFunction(functionNode, new FunctionDeclaration(
                name,
                symbolRef,
                groupDeclaration,
                isAsync,
                returnTypeNode,
                parameters,
                hasFunctionError));
    }

    private void buildClassFieldDeclaration(ClassDeclaration classDeclaration, ClassFieldNode classFieldNode) {
        String fieldName = classFieldNode.name.value;
        BoundTypeNode typeNode = bindType(classFieldNode.type);

        boolean hasError = false;
        PropertyReference propertyRef = UnknownPropertyReference.instance;
        if (classDeclaration.hasMember(fieldName)) {
            hasError = true;
            addDiagnostic(BinderErrors.MemberAlreadyDeclared, classFieldNode.name, fieldName);
        } else {
            SType baseType = classDeclaration.getDeclaredType().getBaseType();
            if (MemberLookup.getProperties(baseType).stream()
                    .filter(p -> !p.isStatic())
                    .filter(p -> p.getVisibility() != Visibility.PRIVATE)
                    .anyMatch(p -> p.getName().equals(fieldName))) {
                addDiagnostic(BinderErrors.BaseClassAlreadyHasMember, classFieldNode.name);
            }
            if (MemberLookup.getMethods(baseType).stream()
                    .filter(m -> !m.isStatic())
                    .filter(m -> m.getVisibility() != Visibility.PRIVATE)
                    .anyMatch(m -> m.getName().equals(fieldName))) {
                addDiagnostic(BinderErrors.BaseClassAlreadyHasMember, classFieldNode.name);
            }

            propertyRef = classDeclaration.getDeclaredType().addField(
                    typeNode.type,
                    fieldName,
                    classFieldNode.modifiers.getVisibility());
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new ClassPropertySymbol(fieldName, typeNode.type, TextRange.combine(classFieldNode.modifiers, classFieldNode.type)));
        classDeclaration.addField(classFieldNode, new ClassFieldDeclaration(fieldName, symbolRef, typeNode, propertyRef, hasError));
    }

    private void validateInterfaceArguments(ClassNode node, SDeclaredType type) {
        if (type.getInterfaces().isEmpty()) {
            return;
        }

        // Different inheritance paths must agree on the arguments of each Java interface.
        Map<Class<?>, SType> seen = new HashMap<>();
        Deque<SType> pending = new ArrayDeque<>();
        // Repeating a raw interface already implemented by the base is legal.
        // It adds no new typed view, including when a Java bridge implements it.
        for (SType direct : type.getInterfaces()) {
            if (!type.getBaseType().isInstanceOf(direct)) {
                pending.add(direct);
            }
        }
        for (SType base = type.getBaseType(); base != null; base = base.getBaseType()) {
            pending.addAll(base.getInterfaces());
        }
        while (!pending.isEmpty()) {
            SType current = pending.removeFirst();
            SType previous = seen.putIfAbsent(current.getJavaClass(), current);
            if (previous == null) {
                pending.addAll(current.getInterfaces());
            } else if (!previous.isInstanceOf(current) || !current.isInstanceOf(previous)) {
                addDiagnostic(BinderErrors.ConflictingInterfaceArguments, node.name, previous, current);
                return;
            }
        }
    }

    private void validateInheritedMethods(ClassNode classNode, ClassDeclaration classDeclaration) {
        SDeclaredType declaredType = classDeclaration.getDeclaredType();
        List<MethodReference> requiredMethods = new ArrayList<>();

        collectAbstractMethods(declaredType.getBaseType(), requiredMethods);
        for (SType interfaceType : declaredType.getInterfaces()) {
            collectInterfaceMethods(interfaceType, requiredMethods);
        }

        for (MethodReference required : requiredMethods) {
            if (!declaredType.hasConcreteImplementation(required)) {
                addDiagnostic(BinderErrors.MissingInheritedMethodImplementation, classNode.name, required.getName());
            }
        }
    }

    private List<MethodReference> getInheritedMethods(SDeclaredType declaredType) {
        List<MethodReference> methods = new ArrayList<>();
        methods.addAll(MemberLookup.getMethods(declaredType.getBaseType()).stream()
                .filter(m -> !m.isStatic())
                .filter(m -> m.getVisibility() != Visibility.PRIVATE)
                .toList());
        for (SType interfaceType : declaredType.getInterfaces()) {
            methods.addAll(MemberLookup.getMethods(interfaceType).stream()
                    .filter(m -> !m.isStatic())
                    .filter(m -> m.getVisibility() != Visibility.PRIVATE)
                    .toList());
        }
        return methods;
    }

    private void collectAbstractMethods(SType type, List<MethodReference> methods) {
        if (type == SJavaObject.instance || type == SUnknown.instance) {
            return;
        }

        MemberLookup.getMethods(type).stream()
                .filter(m -> !m.isStatic())
                .filter(m -> m.getVisibility() != Visibility.PRIVATE)
                .filter(MethodReference::isAbstract)
                .forEach(m -> addRequiredMethod(methods, m));
    }

    private void collectInterfaceMethods(SType type, List<MethodReference> methods) {
        MemberLookup.getMethodsWithoutObjectFallback(type).stream()
                .filter(m -> !m.isStatic())
                .filter(m -> m.getVisibility() != Visibility.PRIVATE)
                .forEach(m -> addRequiredMethod(methods, m));
    }

    private void addRequiredMethod(List<MethodReference> methods, MethodReference candidate) {
        boolean exists = methods.stream()
                .anyMatch(m ->
                        m.getName().equals(candidate.getName()) &&
                        m.getReturn().equals(candidate.getReturn()) &&
                        m.getParameterTypes().equals(candidate.getParameterTypes()));
        if (!exists) {
            methods.add(candidate);
        }
    }

    private void buildClassConstructorDeclaration(ClassDeclaration classDeclaration, ClassConstructorNode constructorNode) {
        BoundParameterListNode parameters = bindParameterList(constructorNode.parameters);
        SMethodFunction functionType = new SMethodFunction(SVoidType.instance, parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));

        boolean hasError = false;
        ConstructorReference constructorRef = UnknownConstructorReference.instance;
        if (classDeclaration.hasConstructor(parameters.parameters)) {
            hasError = true;
            addDiagnostic(BinderErrors.ConstructorAlreadyDeclared, constructorNode.keyword);
        } else {
            constructorRef = classDeclaration.getDeclaredType().addConstructor(
                    functionType,
                    constructorNode.modifiers.getVisibility());
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new ConstructorSymbol(functionType, constructorNode.keyword.getRange()));
        classDeclaration.addConstructor(constructorNode, new ClassConstructorDeclaration(symbolRef, parameters, constructorRef, hasError));
    }

    private void buildClassMethodDeclaration(ClassDeclaration classDeclaration, ClassMethodNode methodNode) {
        if (methodNode.modifiers.isPrivate() && (methodNode.modifiers.isAbstract() || methodNode.modifiers.isVirtual())) {
            addDiagnostic(BinderErrors.PrivateMethodCannotBeVirtual, getVisibilityModifier(methodNode.modifiers));
        }

        boolean isAsync = methodNode.modifiers.isAsync();
        BoundTypeNode typeNode = bindType(methodNode.type);
        SType actualReturnType = isAsync ? SFuture.forScript(typeNode.type) : typeNode.type;
        String methodName = methodNode.name.value;
        BoundParameterListNode parameters = bindParameterList(methodNode.parameters);
        SMethodFunction functionType = new SMethodFunction(actualReturnType, parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));

        boolean hasError = false;
        MethodReference methodRef = UnknownMethodReference.instance;
        if (classDeclaration.hasField(methodName)) {
            hasError = true;
            addDiagnostic(BinderErrors.MemberAlreadyDeclared, methodNode.name, methodName);
        } else if (classDeclaration.hasMethod(methodName, parameters.parameters)) {
            hasError = true;
            addDiagnostic(BinderErrors.MethodAlreadyDeclared, methodNode.name);
        } else {
            SType classType = classDeclaration.getDeclaredType();
            if (MemberLookup.getProperties(classType.getBaseType()).stream()
                    .filter(p -> !p.isStatic())
                    .filter(p -> p.getVisibility() != Visibility.PRIVATE)
                    .anyMatch(p -> p.getName().equals(methodName))) {
                addDiagnostic(BinderErrors.BaseClassAlreadyHasMember, methodNode.name);
            }
            List<SType> parameterTypes = functionType.getParameterTypes();
            List<MethodReference> overrideCandidates = new ArrayList<>();
            for (MethodReference method : getInheritedMethods(classDeclaration.getDeclaredType())) {
                if (!method.getName().equals(methodName)) {
                    continue;
                }
                if (method.matchesOverrideParameters(parameterTypes)) {
                    overrideCandidates.add(method);
                } else if (method.hasSameErasedParameters(parameterTypes)) {
                    addDiagnostic(BinderErrors.InheritedMethodErasureClash, methodNode.name, methodName);
                    break;
                }
            }
            MethodReference overrideCandidateBaseMethod = overrideCandidates.stream().findFirst().orElse(null);
            if (overrideCandidateBaseMethod != null) {
                if (!overrideCandidateBaseMethod.matchesOverrideReturn(actualReturnType)) {
                    addDiagnostic(BinderErrors.MethodOverrideReturnMismatch, methodNode.name);
                } else {
                    if (overrideCandidates.stream()
                            .filter(candidate -> candidate.matchesOverrideReturn(actualReturnType))
                            .anyMatch(candidate -> reducesVisibility(
                                    methodNode.modifiers.getVisibility(),
                                    candidate.getVisibility()))) {
                        addDiagnostic(BinderErrors.CannotReduceMethodVisibility, getVisibilityModifier(methodNode.modifiers));
                    }
                    if (!methodNode.modifiers.isOverride()) {
                        addDiagnostic(BinderErrors.OverrideMissing, methodNode.name);
                    } else if (!overrideCandidateBaseMethod.isVirtual()) {
                        addDiagnostic(BinderErrors.NonVirtualOverride, methodNode.name);
                    } else if (overrideCandidateBaseMethod.isFinal()) {
                        addDiagnostic(BinderErrors.CannotOverrideFinal, methodNode.name);
                    }
                }
            }
            if (methodNode.modifiers.isAbstract()) {
                addDiagnostic(BinderErrors.AbstractMethodNotSupported, methodNode.name);
            }

            methodRef = classDeclaration.getDeclaredType().addMethod(methodNode.modifiers.toMemberModifiers(), functionType, methodName);
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new MethodSymbol(methodName, functionType, TextRange.combine(methodNode.modifiers, methodNode.type)));
        classDeclaration.addMethod(methodNode, new ClassMethodDeclaration(methodName, symbolRef, isAsync, typeNode, parameters, methodRef, hasError));
    }

    private void buildClassOperatorOverloadDeclaration(ClassDeclaration classDeclaration, ClassOperatorOverloadNode overloadNode) {
        UnaryOperator unary = UnaryOperator.fromToken(overloadNode.operator.getTokenType());
        BinaryOperator binary = BinaryOperator.fromToken(overloadNode.operator.getTokenType());

        if (unary == null && binary == null) {
            throw new InternalException();
        }

        boolean processAsUnary;
        if (unary != null) {
            if (binary == null) {
                processAsUnary = true;
            } else {
                processAsUnary = overloadNode.parameters.parameters.size() == 1;
            }
        } else {
            processAsUnary = false;
        }

        if (processAsUnary) {
            buildClassUnaryOperatorOverloadDeclaration(classDeclaration, overloadNode, unary);
        } else {
            buildClassBinaryOperatorOverloadDeclaration(classDeclaration, overloadNode, binary);
        }
    }

    private void buildClassUnaryOperatorOverloadDeclaration(ClassDeclaration classDeclaration, ClassOperatorOverloadNode overloadNode, UnaryOperator operator) {
        BoundTypeNode returnTypeNode = bindType(overloadNode.returnType);
        BoundParameterListNode parameters = bindParameterList(overloadNode.parameters);
        SMethodFunction functionType = new SMethodFunction(returnTypeNode.type, parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));

        boolean hasError = false;
        MethodReference methodRef = UnknownMethodReference.instance;
        if (parameters.parameters.size() != 1) {
            hasError = true;
            addDiagnostic(BinderErrors.UnaryOperationOverloadOneParameters, parameters);
        } else if (!parameters.parameters.getFirst().getType().equals(classDeclaration.getDeclaredType())) {
            hasError = true;
            addDiagnostic(BinderErrors.UnaryOperationOverloadShouldHaveSameParameter, parameters.parameters.getFirst());
        } else if (classDeclaration.hasUnaryOperation(operator)) {
            hasError = true;
            addDiagnostic(BinderErrors.UnaryOperationAlreadyDeclared, parameters);
        } else {
            methodRef = classDeclaration.getDeclaredType().addUnaryOperation(operator, functionType);
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new UnaryOperationSymbol(operator, functionType, TextRange.combine(overloadNode.keyword, overloadNode.returnType)));
        classDeclaration.addUnaryOperation(overloadNode, new ClassUnaryOperationDeclaration(returnTypeNode, operator, parameters, symbolRef, methodRef, hasError));
    }

    private void buildClassBinaryOperatorOverloadDeclaration(ClassDeclaration classDeclaration, ClassOperatorOverloadNode overloadNode, BinaryOperator operator) {
        BoundTypeNode returnTypeNode = bindType(overloadNode.returnType);
        BoundParameterListNode parameters = bindParameterList(overloadNode.parameters);
        SMethodFunction functionType = new SMethodFunction(returnTypeNode.type, parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));

        boolean hasError = false;
        MethodReference methodRef = UnknownMethodReference.instance;
        if (parameters.parameters.size() != 2) {
            hasError = true;
            addDiagnostic(BinderErrors.BinaryOperationOverloadTwoParameters, parameters);
        } else if (!parameters.parameters.getFirst().getType().equals(classDeclaration.getDeclaredType()) && !parameters.parameters.getLast().getType().equals(classDeclaration.getDeclaredType())) {
            hasError = true;
            addDiagnostic(BinderErrors.BinaryOperationOverloadShouldHaveOneParameterType, parameters);
        } else if (classDeclaration.hasBinaryOperation(operator, parameters.parameters.getFirst().getType(), parameters.parameters.getLast().getType())) {
            hasError = true;
            addDiagnostic(BinderErrors.BinaryOperationAlreadyDeclared, parameters);
        } else {
            methodRef = classDeclaration.getDeclaredType().addBinaryOperation(operator, functionType);
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new BinaryOperationSymbol(operator, functionType, TextRange.combine(overloadNode.keyword, overloadNode.returnType)));
        classDeclaration.addBinaryOperation(overloadNode, new ClassBinaryOperationDeclaration(returnTypeNode, operator, parameters, symbolRef, methodRef, hasError));
    }

    private void buildExtensionMethodDeclaration(ExtensionDeclaration extensionDeclaration, ClassMethodNode methodNode) {
        validateVisibilityModifierNotAllowed(methodNode.modifiers);
        boolean isAsync = methodNode.modifiers.isAsync();
        BoundTypeNode typeNode = bindType(methodNode.type);
        SType actualReturnType = isAsync ? SFuture.forScript(typeNode.type) : typeNode.type;
        String methodName = methodNode.name.value;
        BoundParameterListNode parameters = bindParameterList(methodNode.parameters);
        SMethodFunction functionType = new SMethodFunction(actualReturnType, parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));

        SType baseType = extensionDeclaration.getBaseType();

        boolean hasError = false;
        MethodReference methodRef = UnknownMethodReference.instance;
        if (MemberLookup.getProperties(baseType).stream()
                .filter(p -> !p.isStatic())
                .anyMatch(p -> p.getName().equals(methodName))) {
            hasError = true;
            addDiagnostic(BinderErrors.MemberAlreadyDeclared, methodNode.name, methodName);
        } else if (hasInstanceMethod(baseType, methodName, parameters.parameters)) {
            hasError = true;
            addDiagnostic(BinderErrors.MethodAlreadyDeclared, methodNode.name);
        } else if (declarationTable.hasExtensionMethod(baseType, methodName, parameters.parameters)) {
            hasError = true;
            addDiagnostic(BinderErrors.ExtensionMethodAlreadyDeclared, methodNode.name);
        } else {
            String internalMethodName = declarationTable.generateExtensionMethodInternalName(baseType, methodName);
            ExtensionMethodReference extMethodReference = new ExtensionMethodReference(baseType, methodName, functionType, internalMethodName);
            methodRef = extMethodReference;
            declarationTable.addExtensionMethod(extMethodReference);
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new MethodSymbol(methodName, functionType, TextRange.combine(methodNode.modifiers, methodNode.type)));
        extensionDeclaration.addMethod(methodNode, new ClassMethodDeclaration(methodName, symbolRef, isAsync, typeNode, parameters, methodRef, hasError));
    }

    private void buildExtensionOperatorOverloadDeclaration(ExtensionDeclaration extensionDeclaration, ClassOperatorOverloadNode overloadNode) {
        UnaryOperator unary = UnaryOperator.fromToken(overloadNode.operator.getTokenType());
        BinaryOperator binary = BinaryOperator.fromToken(overloadNode.operator.getTokenType());

        if (unary == null && binary == null) {
            throw new InternalException();
        }

        boolean processAsUnary;
        if (unary != null) {
            if (binary == null) {
                processAsUnary = true;
            } else {
                processAsUnary = overloadNode.parameters.parameters.size() == 1;
            }
        } else {
            processAsUnary = false;
        }

        if (processAsUnary) {
            buildExtensionUnaryOperatorOverloadDeclaration(extensionDeclaration, overloadNode, unary);
        } else {
            buildExtensionBinaryOperatorOverloadDeclaration(extensionDeclaration, overloadNode, binary);
        }
    }

    private void buildExtensionUnaryOperatorOverloadDeclaration(ExtensionDeclaration extensionDeclaration, ClassOperatorOverloadNode overloadNode, UnaryOperator operator) {
        BoundTypeNode returnTypeNode = bindType(overloadNode.returnType);
        BoundParameterListNode parameters = bindParameterList(overloadNode.parameters);
        SMethodFunction functionType = new SMethodFunction(returnTypeNode.type, parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));

        boolean hasError = false;
        UnaryOperation operation = UndefinedUnaryOperation.instance;
        if (parameters.parameters.size() != 1) {
            hasError = true;
            addDiagnostic(BinderErrors.UnaryOperationOverloadOneParameters, parameters);
        } else if (!parameters.parameters.getFirst().getType().equals(extensionDeclaration.getBaseType())) {
            hasError = true;
            addDiagnostic(BinderErrors.UnaryOperationOverloadShouldHaveSameParameter, parameters.parameters.getFirst());
        } else if (declarationTable.hasExtensionUnaryOperationOverload(extensionDeclaration.getBaseType(), operator)) {
            hasError = true;
            addDiagnostic(BinderErrors.UnaryOperationAlreadyDeclared, parameters);
        } else {
            String internalMethodName = declarationTable.generateExtensionOperationOverloadInternalName(extensionDeclaration.getBaseType(), operator.name().toLowerCase());
            ExtensionUnaryOperation extOperation = new ExtensionUnaryOperation(operator, returnTypeNode.type, extensionDeclaration.getBaseType(), internalMethodName);
            operation = extOperation;
            declarationTable.addExtensionUnaryOperation(extOperation);
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new UnaryOperationSymbol(operator, functionType, TextRange.combine(overloadNode.keyword, overloadNode.returnType)));
        extensionDeclaration.addUnaryOperation(overloadNode, new ExtensionUnaryOperationDeclaration(returnTypeNode, parameters, symbolRef, operation, hasError));
    }

    private void buildExtensionBinaryOperatorOverloadDeclaration(ExtensionDeclaration extensionDeclaration, ClassOperatorOverloadNode overloadNode, BinaryOperator operator) {
        BoundTypeNode returnTypeNode = bindType(overloadNode.returnType);
        BoundParameterListNode parameters = bindParameterList(overloadNode.parameters);
        SMethodFunction functionType = new SMethodFunction(returnTypeNode.type, parameters.parameters.stream().map(pn -> new MethodParameter(pn.getName().value, pn.getType())).toArray(MethodParameter[]::new));

        boolean hasError = false;
        BinaryOperation operation = UndefinedBinaryOperation.instance;
        if (parameters.parameters.size() != 2) {
            hasError = true;
            addDiagnostic(BinderErrors.BinaryOperationOverloadTwoParameters, parameters);
        } else if (!parameters.parameters.getFirst().getType().equals(extensionDeclaration.getBaseType()) && !parameters.parameters.getLast().getType().equals(extensionDeclaration.getBaseType())) {
            hasError = true;
            addDiagnostic(BinderErrors.BinaryOperationOverloadShouldHaveOneParameterType, parameters);
        } else if (declarationTable.hasExtensionBinaryOperationOverload(operator, parameters.parameters.getFirst().getType(), parameters.parameters.getLast().getType())) {
            hasError = true;
            addDiagnostic(BinderErrors.BinaryOperationAlreadyDeclared, parameters);
        } else {
            String internalMethodName = declarationTable.generateExtensionOperationOverloadInternalName(extensionDeclaration.getBaseType(), operator.name().toLowerCase());
            ExtensionBinaryOperation extOperation = new ExtensionBinaryOperation(operator, returnTypeNode.type, parameters.parameters.getFirst().getType(), parameters.parameters.getLast().getType(), internalMethodName);
            operation = extOperation;
            declarationTable.addExtensionBinaryOperation(extOperation);
        }

        SymbolRef symbolRef = new ImmutableSymbolRef(new BinaryOperationSymbol(operator, functionType, TextRange.combine(overloadNode.keyword, overloadNode.returnType)));
        extensionDeclaration.addBinaryOperation(overloadNode, new ExtensionBinaryOperationDeclaration(returnTypeNode, parameters, symbolRef, operation, hasError));
    }

    private boolean hasInstanceMethod(SType type, String name, List<BoundParameterNode> parameters) {
        for (MethodReference method : MemberLookup.getMethods(type)) {
            if (method.isStatic()) {
                continue;
            }
            if (!method.getName().equals(name)) {
                continue;
            }

            List<SType> parameterTypes = method.getParameterTypes();
            if (parameterTypes.size() != parameters.size()) {
                continue;
            }

            boolean same = true;
            for (int i = 0; i < parameters.size(); i++) {
                if (!parameterTypes.get(i).equals(parameters.get(i).getType())) {
                    same = false;
                    break;
                }
            }

            if (same) {
                return true;
            }
        }

        return false;
    }

    private void validateVisibilityModifierNotAllowed(ModifiersNode modifiers) {
        for (Token token : modifiers.tokens) {
            if (isVisibilityModifier(token)) {
                addDiagnostic(BinderErrors.VisibilityModifierNotAllowed, token);
            }
        }
    }

    private Token getVisibilityModifier(ModifiersNode modifiers) {
        return modifiers.tokens.stream()
                .filter(this::isVisibilityModifier)
                .findFirst()
                .orElseThrow(InternalException::new);
    }

    private boolean isVisibilityModifier(Token token) {
        return token.is(TokenType.PUBLIC) || token.is(TokenType.PROTECTED) || token.is(TokenType.PRIVATE);
    }

    private boolean reducesVisibility(Visibility visibility, Visibility baseVisibility) {
        return switch (baseVisibility) {
            case PUBLIC -> visibility != Visibility.PUBLIC;
            case PROTECTED -> visibility == Visibility.PRIVATE;
            case PRIVATE -> false;
        };
    }

    private void addVariablesToContext(List<SymbolRef> refs) {
        for (SymbolRef ref : refs) {
            context.addLocalVariable(ref);
        }
    }

    @Nullable
    private SymbolRef getSymbol(String name) {
        SymbolRef symbolRef = context.getLocalSymbol(name, inferredReturns == null);
        if (symbolRef == null) {
            symbolRef = declarationTable.getSymbol(name);
        }
        if (symbolRef == null) {
            symbolRef = context.getStaticSymbol(name);
        }
        // Bound names register references on their symbol, even in a trial.
        return inferredReturns != null && symbolRef != null ? new MutableSymbolRef(symbolRef.get()) : symbolRef;
    }

    private void pushScope() {
        context = context.createChild();
    }

    private void pushScope(Frame frame) {
        context = context.createChild(frame);
    }

    private void pushFunctionScope(SType returnType, boolean isAsync) {
        context = context.createInstanceMethod(returnType, isAsync);
    }

    private void pushFunctionScope(SType returnType, boolean isAsync, String sourceMethodName) {
        context = context.createInstanceMethod(returnType, isAsync, sourceMethodName);
    }

    private void pushStaticFunctionScope(SType returnType, boolean isAsync, String sourceMethodName) {
        context = context.createStaticFunction(returnType, isAsync, sourceMethodName);
    }

    private void pushClassScope(SDeclaredType type) {
        context = context.createClass(type);
    }

    private void pushExtensionScope(SType type) {
        context = context.createExtension(type);
    }

    private void pushConstructorScope() {
        context = context.createClassMethod(SVoidType.instance, false, "<init>");
    }

    private void pushMethodScope(SType returnType, boolean isAsync, String sourceMethodName) {
        context = context.createClassMethod(returnType, isAsync, sourceMethodName);
    }

    private void pushStaticMethodScope(SType returnType, String sourceMethodName) {
        context = context.createClassStaticMethod(returnType, sourceMethodName);
    }

    private void popScope() {
        context = context.getParent();
    }

    private void addParametersToContext(BoundParameterListNode parameterListNode) {
        for (BoundParameterNode parameter : parameterListNode.parameters) {
            BoundTypeNode typeNode = parameter.getTypeNode();
            parameter.getName().symbolRef.set(typeNode instanceof BoundRefTypeNode ref ?
                    context.addLocalRefParameter(parameter.getName().value, (SByReference) ref.type, ref.underlying.type, parameter.getRange()) :
                    context.addLocalParameter(parameter.getName().value, typeNode.type, parameter.getRange()));
        }
    }

    private void addDiagnostic(ErrorCode code, Locatable locatable, Object... parameters) {
        diagnostics.add(new DiagnosticMessage(code, locatable, parameters));
    }

    private int parseHex(char ch) {
        if ('0' <= ch && ch <= '9') {
            return ch - '0';
        }
        if ('A' <= ch && ch <= 'F') {
            return 10 + ch - 'A';
        }
        if ('a' <= ch && ch <= 'f') {
            return 10 + ch - 'a';
        }
        throw new InternalException();
    }

    private record ExpressionPair(boolean result, BoundExpressionNode expression1, BoundExpressionNode expression2) {
        public ExpressionPair(BoundExpressionNode expression1, BoundExpressionNode expression2) {
            this(true, expression1, expression2);
        }
    }

    private record ArgumentsCast<T extends Invocable>(T invocable, List<ConversionInfo> conversions, BitSet targets, ArgumentMatch match, ConversionCost cost) {}

    // Break conversion-count ties by preserving nullable arguments and lambda
    // results, then prefer exact unboxing over progressively wider primitives.
    private static class ConversionCost implements Comparable<ConversionCost> {
        int casts;
        int boxedConversions;
        int widening;
        int unboxings;

        void recordBoxedConversion(ConversionInfo conversion) {
            CastOperation cast = conversion.cast();
            if (cast == null || !(cast.getSrcType() instanceof SBoxedType boxed)) {
                return;
            }
            boxedConversions++;
            if (cast.getDstType() instanceof SValueType) {
                unboxings++;
            }
            // Count reachable primitive types below the destination. For
            // Integer -> long only int qualifies. Integer -> double also admits long and float32.
            for (CastOperation step : boxed.getImplicitCasts()) {
                if (step.getDstType() instanceof SValueType primitive &&
                        primitive.getBoxed() != cast.getDstType() &&
                        SType.implicitCastTo(primitive, cast.getDstType()) != null) {
                    widening++;
                }
            }
        }

        @Override
        public int compareTo(ConversionCost other) {
            int result = Integer.compare(casts, other.casts);
            if (result == 0) {
                result = Integer.compare(boxedConversions, other.boxedConversions);
            }
            if (result == 0) {
                result = Integer.compare(widening, other.widening);
            }
            return result != 0 ? result : Integer.compare(unboxings, other.unboxings);
        }
    }

    private record BindInvocableArgsResult<T extends Invocable>(
            T invocable,
            BoundArgumentsListNode argumentsListNode,
            boolean noInvocables,
            boolean noOverload,
            boolean noArgumentConversions) {}

    private record PatternFlow(
            BoundPatternNode pattern,
            List<SymbolRef> whenTrueLocals,
            List<SymbolRef> whenFalseLocals
    ) {
        public PatternFlow(BoundPatternNode pattern) {
            this(pattern, List.of(), List.of());
        }
    }

    private record BinaryOperationResolveResult(
            @Nullable CastOperation leftCast,
            BinaryOperation operation,
            @Nullable CastOperation rightCast
    ) {
        public BinaryOperationResolveResult(BinaryOperation operation) {
            this(null, operation, null);
        }
    }
}