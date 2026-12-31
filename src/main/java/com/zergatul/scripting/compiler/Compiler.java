package com.zergatul.scripting.compiler;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.analysis.AnalysisResult;
import com.zergatul.scripting.analysis.Analyzer;
import com.zergatul.scripting.analysis.ExpressionAnalysisResult;
import com.zergatul.scripting.binding.*;
import com.zergatul.scripting.binding.nodes.*;
import com.zergatul.scripting.compiler.frames.*;
import com.zergatul.scripting.generator.BinderTreeGenerator;
import com.zergatul.scripting.generator.GeneratorStackEntryType;
import com.zergatul.scripting.generator.StateBoundary;
import com.zergatul.scripting.parser.AssignmentOperator;
import com.zergatul.scripting.binding.nodes.BoundNodeType;
import com.zergatul.scripting.runtime.*;
import com.zergatul.scripting.symbols.*;
import com.zergatul.scripting.type.*;
import com.zergatul.scripting.type.operation.StringConcatOperation;
import com.zergatul.scripting.visitors.ExternalParameterVisitor;
import com.zergatul.scripting.visitors.LiftedVariablesVisitor;
import com.zergatul.scripting.visitors.LocalParameterVisitor;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.*;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.lang.invoke.*;
import java.lang.reflect.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static com.zergatul.scripting.compiler.GeneratorMembers.*;
import static org.objectweb.asm.Opcodes.*;

public class Compiler {

    private static final int CLASS_FILE_VERSION = V21;

    private final CompilationParameters parameters;

    public Compiler(CompilationParameters parameters) {
        this.parameters = parameters;
    }

    /** Generates the program class and instantiates it */
    public InstanceCompilationResult compileInstance(String code) {
        ClassCompilationResult result = compileClass(code);
        if (result.isSuccess()) {
            Object instance = createInstance(result.getProgram());
            return InstanceCompilationResult.success(instance);
        } else {
            return InstanceCompilationResult.failed(result.getDiagnostics());
        }
    }

    /** Generates the program class without instantiating it or running user static initializers. */
    public ClassCompilationResult compileClass(String code) {
        AnalysisResult analysis = new Analyzer().analyze(code, parameters);
        BinderOutput binderOutput = analysis.binderOutput();

        if (binderOutput.diagnostics().isEmpty()) {
            return ClassCompilationResult.success(compileUnit(binderOutput));
        } else {
            return ClassCompilationResult.failed(binderOutput.diagnostics());
        }
    }

    public ExpressionCompilationResult compileAsExpression(String code) {
        ExpressionAnalysisResult analysis = new Analyzer().analyzeAsExpression(code, parameters);
        BinderExpressionOutput binderOutput = analysis.binderOutput();

        if (binderOutput.diagnostics().isEmpty()) {
            return ExpressionCompilationResult.success(compileExpressionUnit(binderOutput));
        } else {
            return ExpressionCompilationResult.failed(binderOutput.diagnostics());
        }
    }

    private Class<?> compileUnit(BinderOutput output) {
        BoundCompilationUnitNode unit = output.unit();

        CompilerContext context = parameters.getContext();
        context.setClassLoaderContext(new ClassLoaderContext(context.getJavaTypeClassLoader()));
        String name = "com/zergatul/scripting/dynamic/" + parameters.getMainClassName();
        ClassWriter writer = context.createClassWriter(
                CLASS_FILE_VERSION,
                ACC_PUBLIC,
                name,
                Type.getInternalName(Object.class),
                new String[] { Type.getInternalName(parameters.getFunctionalInterface()) });
        emitSourceFile(writer);
        context.setClassName(name);
        context.setClassWriter(writer);

        context.copyGenericFunctionsFrom(output.context());

        compileCompilationUnitMembers(unit, writer, context);
        buildEmptyConstructor(writer);
        buildMainMethod(unit, writer, name, context);

        writer.visitEnd();

        compileMethodHandleCache(context);

        byte[] bytecode = writer.toByteArray();
        saveClassFile(name, bytecode);

        return context.defineClass(name.replace('/', '.'), bytecode);
    }

    private ExpressionEvaluator compileExpressionUnit(BinderExpressionOutput output) {
        BoundExpressionUnitNode unit = output.unit();

        CompilerContext context = parameters.getContext();
        context.setClassLoaderContext(new ClassLoaderContext(context.getJavaTypeClassLoader()));
        String name = "com/zergatul/scripting/dynamic/" + parameters.getMainClassName();
        ClassWriter writer = context.createClassWriter(
                CLASS_FILE_VERSION,
                ACC_PUBLIC,
                name,
                Type.getInternalName(Object.class),
                new String[] { Type.getInternalName(ExpressionEvaluator.class) });
        emitSourceFile(writer);
        context.setClassName(name);
        context.setClassWriter(writer);

        buildEmptyConstructor(writer);
        buildExpressionEvaluatorMainMethod(unit, writer, context);

        writer.visitEnd();

        compileMethodHandleCache(context);

        byte[] bytecode = writer.toByteArray();
        saveClassFile(name, bytecode);

        @SuppressWarnings("unchecked")
        Class<ExpressionEvaluator> dynamic = (Class<ExpressionEvaluator>) context.defineClass(name.replace('/', '.'), bytecode);
        return createInstance(dynamic);
    }

    private <T> T createInstance(Class<T> dynamic) {
        Constructor<T> constructor;
        try {
            constructor = dynamic.getConstructor();
        } catch (NoSuchMethodException e) {
            throw new InternalException();
        }

        T instance;
        try {
            instance = constructor.newInstance();
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            throw new InternalException();
        }

        return instance;
    }

    private void compileCompilationUnitMembers(BoundCompilationUnitNode unit, ClassWriter writer, CompilerContext context) {
        List<BoundStaticVariableNode> fields = new ArrayList<>();
        List<BoundFunctionDeclarationNode> functions = new ArrayList<>();
        List<BoundClassNode> classes = new ArrayList<>();
        List<BoundExtensionNode> extensions = new ArrayList<>();
        for (BoundCompilationUnitMemberNode member : unit.members.members) {
            switch (member.getNodeType()) {
                case STATIC_VARIABLE -> fields.add((BoundStaticVariableNode) member);
                case FUNCTION_DECLARATION -> functions.add((BoundFunctionDeclarationNode) member);
                case CLASS_DECLARATION -> classes.add((BoundClassNode) member);
                case EXTENSION_DECLARATION -> extensions.add((BoundExtensionNode) member);
                case IMPORT, TYPE_ALIAS -> {}
                default -> throw new InternalException();
            }
        }

        // Function signatures can reference script classes before their bytecode is emitted.
        for (BoundClassNode classNode : classes) {
            classNode.getDeclaredType().setInternalName(context.getClassName() + "$" + classNode.name.value);
        }
        compileGenericFunctions(context.getGenericFunctions(), context);
        configureFunctionInternalNames(functions);
        compileClasses(classes, writer, context);
        compileExtensions(extensions, writer, context);
        compileStaticVariables(fields, writer, context);
        compileFunctions(functions, writer, context);
    }

    private void configureFunctionInternalNames(List<BoundFunctionDeclarationNode> functions) {
        var entry = parameters.getEntryPoint();
        Set<String> descriptors = new HashSet<>();
        descriptors.add(entry.getMethodDescriptor());
        for (var method : InterfaceHelper.getFuncInterfaceMethods(entry.getJavaClass())) {
            descriptors.add(Type.getMethodDescriptor(method));
        }
        for (BoundFunctionDeclarationNode function : functions) {
            Function symbol = (Function) function.name.getSymbolOrThrow();
            if (symbol.getName().equals(entry.getMethodName()) &&
                    descriptors.contains(symbol.getFunctionType().getMethodDescriptor())) {
                symbol.useGeneratedInternalName();
            }
        }
    }

    private void compileClasses(List<BoundClassNode> classNodes, ClassWriter writer, CompilerContext context) {
        sortClassNodes(classNodes);

        // Methods may merge types whose classes have not been emitted yet.
        for (BoundClassNode classNode : classNodes) {
            SDeclaredType type = classNode.getDeclaredType();
            context.registerClass(
                    type.getInternalName(), ACC_PUBLIC, type.getBaseType().getInternalName(),
                    type.getInterfaces().stream().map(SType::getInternalName).toArray(String[]::new));
        }

        for (BoundClassNode classNode : classNodes) {
            SDeclaredType declaredType = classNode.getDeclaredType();
            String name = declaredType.getInternalName();

            writer.visitInnerClass(
                    name,
                    context.getClassName(),
                    classNode.name.value,
                    ACC_PUBLIC | ACC_STATIC);

            ClassWriter innerWriter = context.createClassWriter(
                    CLASS_FILE_VERSION,
                    ACC_PUBLIC,
                    name,
                    declaredType.getBaseType().getInternalName(),
                    declaredType.getInterfaces().stream().map(SType::getInternalName).toArray(String[]::new));

            AnnotationVisitor annotationVisitor = innerWriter.visitAnnotation(Type.getDescriptor(CustomType.class), true);
            annotationVisitor.visit("name", classNode.name.value);
            annotationVisitor.visitEnd();

            innerWriter.visitInnerClass(
                    name,
                    context.getClassName(),
                    classNode.name.value,
                    ACC_PUBLIC | ACC_STATIC);

            CompilerContext classContext = context.createClass(classNode.getDeclaredType());
            classContext.setClassWriter(innerWriter);
            for (BoundClassMemberNode member : classNode.members) {
                compileClassMember(innerWriter, member, classContext);
            }
            for (SDeclaredType.Bridge bridge : classNode.getDeclaredType().getBridges()) {
                MethodReference target = bridge.target();
                String descriptor = target instanceof NativeMethodReference nativeMethod ?
                        Type.getMethodDescriptor(nativeMethod.getUnderlying()) : target.getDescriptor();
                buildBridge(innerWriter, name, bridge.contract(), descriptor, getVisibilityModifier(target.getVisibility()));
            }

            // add default constructor
            if (classNode.defaultBaseConstructor != null) {
                MethodVisitor constructorVisitor = innerWriter.visitMethod(ACC_PUBLIC, "<init>", Type.getMethodDescriptor(Type.VOID_TYPE), null, null);
                constructorVisitor.visitCode();
                constructorVisitor.visitVarInsn(ALOAD, 0);
                classNode.defaultBaseConstructor.compileInvoke(constructorVisitor);
                constructorVisitor.visitInsn(RETURN);
                constructorVisitor.visitMaxs(0, 0);
                constructorVisitor.visitEnd();
            }

            innerWriter.visitEnd();

            byte[] bytecode = innerWriter.toByteArray();
            saveClassFile(name, bytecode);

            Class<?> innerClass = context.defineClass(name.replace('/', '.'), bytecode);
            classNode.getDeclaredType().setJavaClass(innerClass);
        }
    }

    private void sortClassNodes(List<BoundClassNode> classNodes) {
        // sort classes so base classes always come first
        classNodes.sort(Comparator.comparingInt(classNode -> classNode.getDeclaredType().getInheritanceDepth()));
    }

    private void compileClassMember(ClassWriter writer, BoundClassMemberNode member, CompilerContext context) {
        switch (member.getNodeType()) {
            case CLASS_FIELD -> compileClassField(writer, (BoundClassFieldNode) member);
            case CLASS_CONSTRUCTOR -> compileClassConstructor(writer, (BoundClassConstructorNode) member, context);
            case CLASS_METHOD -> compileClassMethod(writer, (BoundClassMethodNode) member, context);
            case CLASS_UNARY_OPERATION -> compileClassUnaryOperation(writer, (BoundClassUnaryOperationNode) member, context);
            case CLASS_BINARY_OPERATION -> compileClassBinaryOperation(writer, (BoundClassBinaryOperationNode) member, context);
            default -> throw new InternalException();
        }
    }

    private void compileClassField(ClassWriter writer, BoundClassFieldNode field) {
        writer.visitField(
                getVisibilityModifier(field.property.getVisibility()),
                field.name.value,
                field.typeNode.type.getDescriptor(),
                null, null);
    }

    private void compileClassConstructor(ClassWriter writer, BoundClassConstructorNode constructor, CompilerContext context) {
        MethodVisitor constructorVisitor = writer.visitMethod(
                getVisibilityModifier(constructor.constructor.getVisibility()),
                "<init>",
                constructor.functionType.getMethodDescriptor(),
                null,
                null);
        constructorVisitor.visitCode();

        context = context.createClassMethod(SVoidType.instance, false, "<init>");
        for (BoundParameterNode parameter : constructor.parameters.parameters) {
            context.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
        }

        // A base(...) or this(...) argument can capture a constructor parameter.
        if (!constructor.lifted.isEmpty()) {
            compileClosureClass(constructorVisitor, context, constructor.lifted);
        }

        constructorVisitor.visitVarInsn(ALOAD, 0);
        for (BoundExpressionNode expression : constructor.initializer.arguments.arguments) {
            compileExpression(constructorVisitor, context, expression);
        }
        constructor.initializer.constructor.compileInvoke(constructorVisitor);

        compileStatement(constructorVisitor, context, constructor.body);

        constructorVisitor.visitInsn(RETURN);
        constructorVisitor.visitMaxs(0, 0);
        constructorVisitor.visitEnd();
    }

    private void compileClassMethod(ClassWriter writer, BoundClassMethodNode methodNode, CompilerContext context) {
        int methodModifiers = getVisibilityModifier(methodNode.method.getVisibility());
        if (methodNode.syntaxNode.modifiers.isFinal()) {
            methodModifiers |= ACC_FINAL;
        }

        MethodVisitor methodVisitor = writer.visitMethod(methodModifiers, methodNode.name.value, methodNode.functionType.getMethodDescriptor(), null, null);
        methodVisitor.visitCode();

        context = context.createClassMethod(
                methodNode.functionType.getReturnType(),
                methodNode.isAsync(),
                methodNode.name.value);
        for (BoundParameterNode parameter : methodNode.parameters.parameters) {
            context.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
        }

        if (methodNode.isAsync()) {
            compileAsyncBoundStatementList(
                    methodVisitor,
                    writer,
                    methodNode.method.getOwner().getInternalName(),
                    context,
                    new BoundStatementsListNode(List.of(methodNode.body)));
        } else {
            if (!methodNode.lifted.isEmpty()) {
                compileClosureClass(methodVisitor, context, methodNode.lifted);
            }

            compileStatement(methodVisitor, context, methodNode.body);
            if (methodNode.functionType.getReturnType() == SVoidType.instance) {
                methodVisitor.visitInsn(RETURN);
            }
        }

        methodVisitor.visitMaxs(0, 0);
        methodVisitor.visitEnd();
    }

    private int getVisibilityModifier(Visibility visibility) {
        return switch (visibility) {
            case PUBLIC -> ACC_PUBLIC;
            case PROTECTED -> ACC_PROTECTED;
            case PRIVATE -> ACC_PRIVATE;
        };
    }

    private void compileClassUnaryOperation(ClassWriter writer, BoundClassUnaryOperationNode unaryOperationNode, CompilerContext context) {
        int methodModifiers = ACC_PUBLIC | ACC_STATIC;

        MethodVisitor methodVisitor = writer.visitMethod(methodModifiers, unaryOperationNode.method.getName(), unaryOperationNode.functionType.getMethodDescriptor(), null, null);
        methodVisitor.visitCode();

        context = context.createClassStaticMethod(
                unaryOperationNode.functionType.getReturnType(),
                unaryOperationNode.method.getName());
        for (BoundParameterNode parameter : unaryOperationNode.parameters.parameters) {
            context.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
        }

        if (!unaryOperationNode.lifted.isEmpty()) {
            compileClosureClass(methodVisitor, context, unaryOperationNode.lifted);
        }

        compileStatement(methodVisitor, context, unaryOperationNode.body);
        if (unaryOperationNode.functionType.getReturnType() == SVoidType.instance) {
            methodVisitor.visitInsn(RETURN);
        }

        methodVisitor.visitMaxs(0, 0);
        methodVisitor.visitEnd();
    }

    private void compileClassBinaryOperation(ClassWriter writer, BoundClassBinaryOperationNode binaryOperationNode, CompilerContext context) {
        int methodModifiers = ACC_PUBLIC | ACC_STATIC;

        MethodVisitor methodVisitor = writer.visitMethod(methodModifiers, binaryOperationNode.method.getName(), binaryOperationNode.functionType.getMethodDescriptor(), null, null);
        methodVisitor.visitCode();

        context = context.createClassStaticMethod(
                binaryOperationNode.functionType.getReturnType(),
                binaryOperationNode.method.getName());
        for (BoundParameterNode parameter : binaryOperationNode.parameters.parameters) {
            context.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
        }

        if (!binaryOperationNode.lifted.isEmpty()) {
            compileClosureClass(methodVisitor, context, binaryOperationNode.lifted);
        }

        compileStatement(methodVisitor, context, binaryOperationNode.body);
        if (binaryOperationNode.functionType.getReturnType() == SVoidType.instance) {
            methodVisitor.visitInsn(RETURN);
        }

        methodVisitor.visitMaxs(0, 0);
        methodVisitor.visitEnd();
    }

    private void compileExtensions(List<BoundExtensionNode> extensions, ClassWriter writer, CompilerContext context) {
        for (BoundExtensionNode extension : extensions) {
            CompilerContext extensionContext = context.createExtension(extension.typeNode.type);
            for (BoundExtensionMemberNode memberNode : extension.members) {
                switch (memberNode.getNodeType()) {
                    case EXTENSION_METHOD -> compileExtensionMethod((BoundExtensionMethodNode) memberNode, writer, extensionContext);
                    case EXTENSION_UNARY_OPERATION -> compileExtensionUnaryOperation((BoundExtensionUnaryOperationNode) memberNode, writer, extensionContext);
                    case EXTENSION_BINARY_OPERATION -> compileExtensionBinaryOperation((BoundExtensionBinaryOperationNode) memberNode, writer, extensionContext);
                    default -> throw new InternalException();
                }
            }
        }
    }

    private void compileExtensionMethod(BoundExtensionMethodNode methodNode, ClassWriter writer, CompilerContext context) {
        MethodSymbol symbol = (MethodSymbol) methodNode.name.getSymbolOrThrow();
        SFunction type = (SFunction) symbol.getType();

        MethodVisitor visitor = writer.visitMethod(
                ACC_PUBLIC | ACC_STATIC,
                methodNode.method.getInternalName(),
                methodNode.method.getDescriptor(),
                null,
                null);
        visitor.visitCode();

        CompilerContext methodContext = context.createExtensionMethod(
                type.getReturnType(),
                false /*function.isAsync()*/,
                methodNode.method.getInternalName());
        processContextStart(visitor, methodContext);

        LocalVariable thisParameter = methodContext.addLocalParameter("@this", methodNode.method.getOwner(), null);
        methodContext.setStackIndex(thisParameter);

        for (BoundParameterNode parameter : methodNode.parameters.parameters) {
            methodContext.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
        }

        if (methodNode.isAsync()) {
            compileAsyncBoundStatementList(
                    visitor,
                    writer,
                    context.getClassName(),
                    methodContext,
                    new BoundStatementsListNode(List.of(methodNode.body)));
        } else {
            if (!methodNode.lifted.isEmpty()) {
                compileClosureClass(visitor, methodContext, methodNode.lifted);
            }

            compileStatement(visitor, methodContext, methodNode.body);
            if (type.getReturnType() == SVoidType.instance) {
                visitor.visitInsn(RETURN);
            }
        }

        processContextEnd(visitor, methodContext, methodNode.parameters.parameters.stream().map(p -> p.getName().symbolRef.asLocalVariable()).toList());
        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compileExtensionUnaryOperation(BoundExtensionUnaryOperationNode operationNode, ClassWriter writer, CompilerContext context) {
        ExtensionUnaryOperation operation = (ExtensionUnaryOperation) operationNode.operation;

        MethodVisitor methodVisitor = writer.visitMethod(
                ACC_PUBLIC | ACC_STATIC,
                operation.getInternalName(),
                operation.getMethodDescriptor(),
                null, null);
        methodVisitor.visitCode();

        context = context.createClassStaticMethod(operation.getResultType(), operation.getInternalName());
        for (BoundParameterNode parameter : operationNode.parameters.parameters) {
            context.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
        }

        if (!operationNode.lifted.isEmpty()) {
            compileClosureClass(methodVisitor, context, operationNode.lifted);
        }

        compileStatement(methodVisitor, context, operationNode.body);
        if (operation.getResultType() == SVoidType.instance) {
            methodVisitor.visitInsn(RETURN);
        }

        methodVisitor.visitMaxs(0, 0);
        methodVisitor.visitEnd();
    }

    private void compileExtensionBinaryOperation(BoundExtensionBinaryOperationNode operationNode, ClassWriter writer, CompilerContext context) {
        ExtensionBinaryOperation operation = (ExtensionBinaryOperation) operationNode.operation;

        MethodVisitor methodVisitor = writer.visitMethod(
                ACC_PUBLIC | ACC_STATIC,
                operation.getInternalName(),
                operation.getMethodDescriptor(),
                null, null);
        methodVisitor.visitCode();

        context = context.createClassStaticMethod(operation.getResultType(), operation.getInternalName());
        for (BoundParameterNode parameter : operationNode.parameters.parameters) {
            context.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
        }

        if (!operationNode.lifted.isEmpty()) {
            compileClosureClass(methodVisitor, context, operationNode.lifted);
        }

        compileStatement(methodVisitor, context, operationNode.body);
        if (operation.getResultType() == SVoidType.instance) {
            methodVisitor.visitInsn(RETURN);
        }

        methodVisitor.visitMaxs(0, 0);
        methodVisitor.visitEnd();
    }

    private void compileGenericFunctions(List<SGenericFunction> functions, CompilerContext context) {
        for (SGenericFunction function : functions) {
            String name = "com/zergatul/scripting/dynamic/GenericFunction_" + context.getNextUniqueIndex();
            function.setInternalName(name);

            ClassWriter writer = context.createClassWriter(
                    CLASS_FILE_VERSION,
                    ACC_PUBLIC | ACC_ABSTRACT | ACC_INTERFACE,
                    function.getInternalName(),
                    Type.getInternalName(Object.class),
                    null);

            MethodVisitor visitor = writer.visitMethod(
                    ACC_PUBLIC | ACC_ABSTRACT,
                    function.getMethodName(),
                    function.getMethodDescriptor(),
                    null,
                    null);
            visitor.visitEnd();

            writer.visitEnd();

            String shortName = function.getShortClassName();
            byte[] bytecode = writer.toByteArray();
            saveClassFile(shortName, bytecode);

            Class<?> interfaceClass = context.defineClass(function.getInternalName().replace('/', '.'), bytecode);
            function.setJavaClass(interfaceClass);
        }
    }

    private void compileStaticVariables(List<BoundStaticVariableNode> staticVariableNodes, ClassWriter writer, CompilerContext context) {
        if (staticVariableNodes.isEmpty()) {
            return;
        }

        for (BoundStaticVariableNode staticVariableNode : staticVariableNodes) {
            FieldVisitor fieldVisitor = writer.visitField(
                    ACC_PUBLIC | ACC_STATIC,
                    staticVariableNode.name.value,
                    Type.getDescriptor(staticVariableNode.type.type.getJavaClass()),
                    null, null);
            fieldVisitor.visitEnd();
        }

        // set static variables values in static constructor
        MethodVisitor visitor = writer.visitMethod(ACC_STATIC, "<clinit>", Type.getMethodDescriptor(Type.VOID_TYPE), null, null);
        visitor.visitCode();
        CompilerContext staticInitializerContext = context.createStaticFunction(
                SVoidType.instance,
                false,
                "<clinit>");
        for (BoundStaticVariableNode staticVariableNode : staticVariableNodes) {
            StaticVariable symbol = (StaticVariable) staticVariableNode.name.getSymbolOrThrow();
            context.addStaticSymbol(staticVariableNode.name.value, staticVariableNode.name.symbolRef);
            if (staticVariableNode.expression != null) {
                compileExpression(visitor, staticInitializerContext, staticVariableNode.expression);
            } else {
                staticVariableNode.type.type.storeDefaultValue(visitor);
            }
            symbol.compileStore(staticInitializerContext, visitor);
        }
        visitor.visitInsn(RETURN);
        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compileFunctions(List<BoundFunctionDeclarationNode> functions, ClassWriter writer, CompilerContext context) {
        for (BoundFunctionDeclarationNode function : functions) {
            Function symbol = (Function) function.name.getSymbolOrThrow();
            SStaticFunction type = symbol.getFunctionType();

            MethodVisitor visitor = writer.visitMethod(
                    ACC_PUBLIC | ACC_STATIC,
                    symbol.getInternalName(),
                    type.getMethodDescriptor(),
                    null,
                    null);
            visitor.visitCode();

            CompilerContext functionContext = context.createStaticFunction(
                    type.getReturnType(),
                    function.isAsync(),
                    function.name.value);
            processContextStart(visitor, functionContext);

            for (BoundParameterNode parameter : function.parameters.parameters) {
                functionContext.setStackIndex((LocalVariable) parameter.getName().getSymbolOrThrow());
            }

            if (function.isAsync()) {
                compileAsyncBoundStatementList(
                        visitor,
                        writer,
                        context.getClassName(),
                        functionContext,
                        new BoundStatementsListNode(List.of(function.body)));
            } else {
                if (!function.lifted.isEmpty()) {
                    compileClosureClass(visitor, functionContext, function.lifted);
                }

                compileStatement(visitor, functionContext, function.body);
                if (type.getReturnType() == SVoidType.instance) {
                    visitor.visitInsn(RETURN);
                }
            }

            processContextEnd(visitor, functionContext, function.parameters.parameters.stream().map(p -> p.getName().symbolRef.asLocalVariable()).toList());
            visitor.visitMaxs(0, 0);
            visitor.visitEnd();
        }
    }

    private static void buildEmptyConstructor(ClassWriter writer) {
        String descriptor = Type.getMethodDescriptor(Type.VOID_TYPE);
        MethodVisitor constructorVisitor = writer.visitMethod(ACC_PUBLIC, "<init>", descriptor, null, null);
        constructorVisitor.visitCode();
        constructorVisitor.visitVarInsn(ALOAD, 0);
        constructorVisitor.visitMethodInsn(INVOKESPECIAL, Type.getInternalName(Object.class), "<init>", Type.getMethodDescriptor(Type.VOID_TYPE), false);
        constructorVisitor.visitInsn(RETURN);
        constructorVisitor.visitMaxs(0, 0);
        constructorVisitor.visitEnd();
    }

    private static String buildLambdaConstructor(String className, ClassWriter writer, List<Variable> closures) {
        for (int i = 0; i < closures.size(); i++) {
            String descriptor = closures.get(i).getType().getDescriptor();
            writer.visitField(ACC_PUBLIC | ACC_FINAL, "closure" + i, descriptor, null, null);
        }

        Type[] arguments = new Type[closures.size()];
        for (int i = 0; i < closures.size(); i++) {
            arguments[i] = Type.getType(closures.get(i).getType().getDescriptor());
        }

        String constructorDescriptor = Type.getMethodDescriptor(Type.VOID_TYPE, arguments);
        MethodVisitor visitor = writer.visitMethod(ACC_PUBLIC, "<init>", constructorDescriptor, null, null);
        visitor.visitCode();
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitMethodInsn(INVOKESPECIAL, Type.getInternalName(Object.class), "<init>", Type.getMethodDescriptor(Type.VOID_TYPE), false);
        for (int i = 0; i < closures.size(); i++) {
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitVarInsn(ALOAD, i + 1);
            String descriptor = closures.get(i).getType().getDescriptor();
            visitor.visitFieldInsn(PUTFIELD, className, "closure" + i, descriptor);
        }
        visitor.visitInsn(RETURN);
        visitor.visitMaxs(0, 0);
        visitor.visitEnd();

        return constructorDescriptor;
    }

    private void buildMainMethod(BoundCompilationUnitNode unit, ClassWriter writer, String className, CompilerContext classContext) {
        var entry = parameters.getEntryPoint();
        String descriptor = entry.getMethodDescriptor();
        buildInterfaceBridges(writer, className, entry, descriptor);
        MethodVisitor visitor = writer.visitMethod(ACC_PUBLIC, entry.getMethodName(), descriptor, null, null);
        visitor.visitCode();

        CompilerContext context = classContext.createInstanceMethod(
                parameters.getReturnType(),
                parameters.isAsync(),
                entry.getMethodName());
        int[] indexes = StackHelper.buildStackIndexes(entry.getActualParameters());
        context.reserveStack(Type.getArgumentsAndReturnSizes(descriptor) >> 2);

        processContextStart(visitor, context);

        ExternalParameterVisitor treeVisitor = new ExternalParameterVisitor();
        unit.statements.accept(treeVisitor);
        List<BoundVariableDeclarationNode> prepend = new ArrayList<>();
        for (Variable variable : treeVisitor.getParameters()) {
            int parameterStackIndex;
            if (variable instanceof LiftedVariable lifted) {
                parameterStackIndex = indexes[((ExternalParameter) lifted.getUnderlying()).getIndex()];
            } else if (variable instanceof ExternalParameter external) {
                parameterStackIndex = indexes[external.getIndex()];
                external.setStackIndex(parameterStackIndex);
            } else {
                throw new InternalException();
            }

            BoundVariableDeclarationNode declaration = new BoundVariableDeclarationNode(
                    new BoundNameExpressionNode(new MutableSymbolRef(variable)),
                    new BoundStackLoadNode(parameterStackIndex, variable.getType()));

            prepend.add(declaration);
        }

        if (!prepend.isEmpty()) {
            unit = unit.withStatements(unit.statements.withPrepend(prepend));
        }

        if (parameters.isAsync()) {
            compileAsyncBoundStatementList(visitor, writer, className, context, unit.statements);
        } else {
            compileStatementList(visitor, context, unit.statements);
        }

        if (!parameters.isAsync() && parameters.getReturnType() == SVoidType.instance) {
            visitor.visitInsn(RETURN);
        }

        processContextEnd(visitor, context);
        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void buildInterfaceBridges(ClassWriter writer, String owner, SFunctionalInterface target, String descriptor) {
        for (var method : InterfaceHelper.getFuncInterfaceMethods(target.getJavaClass())) {
            buildBridge(writer, owner, method, descriptor, ACC_PUBLIC);
        }
    }

    private void buildBridge(ClassWriter writer, String owner, Method method, String descriptor, int visibility) {
        String bridge = Type.getMethodDescriptor(method);
        if (bridge.equals(descriptor)) {
            return;
        }
        MethodVisitor visitor = writer.visitMethod(visibility | ACC_BRIDGE | ACC_SYNTHETIC,
                method.getName(), bridge, null, null);
        visitor.visitCode();
        visitor.visitVarInsn(ALOAD, 0);
        Type[] inputs = Type.getArgumentTypes(descriptor);
        Type[] arguments = Type.getArgumentTypes(bridge);
        int index = 1;
        for (int i = 0; i < arguments.length; i++) {
            Type argument = arguments[i];
            visitor.visitVarInsn(argument.getOpcode(ILOAD), index);
            if (!inputs[i].equals(argument)) {
                visitor.visitTypeInsn(CHECKCAST, inputs[i].getInternalName());
            }
            index += argument.getSize();
        }
        visitor.visitMethodInsn(INVOKEVIRTUAL, owner, method.getName(), descriptor, false);
        Type result = Type.getReturnType(bridge);
        if (!result.equals(Type.getReturnType(descriptor))) {
            visitor.visitTypeInsn(CHECKCAST, result.getInternalName());
        }
        visitor.visitInsn(result.getOpcode(IRETURN));
        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void buildExpressionEvaluatorMainMethod(BoundExpressionUnitNode unit, ClassWriter writer, CompilerContext classContext) {
        Method method;
        try {
            method = ExpressionEvaluator.class.getMethod("evaluate");
        } catch (NoSuchMethodException e) {
            throw new InternalException();
        }

        MethodVisitor visitor = writer.visitMethod(ACC_PUBLIC, method.getName(), Type.getMethodDescriptor(method), null, null);
        visitor.visitCode();

        CompilerContext context = classContext.createInstanceMethod(
                SType.fromJavaType(ExpressionEvaluationResult.class),
                false,
                method.getName());
        context.reserveStack(1);

        processContextStart(visitor, context);

        // due to language limitations, there is no way we will have closures in the main expression

        /*ExternalParameterVisitor treeVisitor = new ExternalParameterVisitor();
        unit.expression.accept(treeVisitor);
        List<BoundVariableDeclarationNode> prepend = new ArrayList<>();
        for (Variable variable : treeVisitor.getParameters()) {
            int parameterStackIndex;
            if (variable instanceof LiftedVariable lifted) {
                parameterStackIndex = 1 + ((ExternalParameter) lifted.getUnderlying()).getIndex();
            } else if (variable instanceof ExternalParameter external) {
                parameterStackIndex = 1 + external.getIndex();
                external.setStackIndex(parameterStackIndex);
            } else {
                throw new InternalException();
            }

            BoundVariableDeclarationNode declaration = new BoundVariableDeclarationNode(
                    new BoundNameExpressionNode(new MutableSymbolRef(variable)),
                    new BoundStackLoadNode(parameterStackIndex, variable.getType()));

            prepend.add(declaration);
        }

        if (!prepend.isEmpty()) {
            unit = unit.withStatements(unit.statements.withPrepend(prepend));
        }*/


        Label tryBlockBegin = new Label();
        Label tryBlockEnd = new Label();
        Label catchBlockBegin = new Label();

        visitor.visitLabel(tryBlockBegin);
        context = context.createChild();
        compileExpression(visitor, context, unit.expression);
        if (unit.expression.type == SVoidType.instance) {
            visitor.visitMethodInsn(
                    INVOKESTATIC,
                    Type.getInternalName(ExpressionEvaluationResult.class),
                    "fromVoid",
                    Type.getMethodDescriptor(Type.getType(ExpressionEvaluationResult.class)),
                    false);
        } else {
            if (unit.expression.type.isReference()) {
                Label notNullLabel = new Label();
                Label nullCheckEnd = new Label();
                // result
                visitor.visitInsn(DUP);
                // result, result
                visitor.visitJumpInsn(IFNONNULL, notNullLabel);
                // result(null)
                visitor.visitInsn(POP);
                // <empty>
                if (unit.expression.type == SNull.instance) {
                    SJavaObject.instance.loadClassObject(visitor);
                } else {
                    unit.expression.type.loadClassObject(visitor); // load potential type, best effort information
                }
                // Class<?>
                visitor.visitMethodInsn(
                        INVOKESTATIC,
                        Type.getInternalName(ExpressionEvaluationResult.class),
                        "fromNull",
                        Type.getMethodDescriptor(Type.getType(ExpressionEvaluationResult.class), Type.getType(Class.class)),
                        false);
                // eval_result
                visitor.visitJumpInsn(GOTO, nullCheckEnd);
                visitor.visitLabel(notNullLabel);
                // result
                visitor.visitInsn(DUP);
                // result, result
                visitor.visitMethodInsn(
                        INVOKEVIRTUAL,
                        Type.getInternalName(Object.class),
                        "getClass",
                        Type.getMethodDescriptor(Type.getType(Class.class)),
                        false);
                // result, Class<?>
                visitor.visitInsn(SWAP);
                // Class<?>, result
                visitor.visitMethodInsn(
                        INVOKESTATIC,
                        Type.getInternalName(ExpressionEvaluationResult.class),
                        "fromValue",
                        Type.getMethodDescriptor(Type.getType(ExpressionEvaluationResult.class), Type.getType(Class.class), Type.getType(Object.class)),
                        false);
                // eval_result
                visitor.visitLabel(nullCheckEnd);
            } else {
                // result (ValueType)
                ((SValueType) unit.expression.type).compileBoxing(visitor);
                // Boxed<result>
                unit.expression.type.loadClassObject(visitor);
                // Boxed<result>, Class<?>
                visitor.visitInsn(SWAP);
                // Class<?>, Boxed<result>
                visitor.visitMethodInsn(
                        INVOKESTATIC,
                        Type.getInternalName(ExpressionEvaluationResult.class),
                        "fromValue",
                        Type.getMethodDescriptor(Type.getType(ExpressionEvaluationResult.class), Type.getType(Class.class), Type.getType(Object.class)),
                        false);
                // eval_result
            }
        }
        visitor.visitInsn(ARETURN);
        context = context.getParent();
        visitor.visitLabel(tryBlockEnd);

        visitor.visitLabel(catchBlockBegin);

        context = context.createChild();
        // exception
        visitor.visitMethodInsn(
                INVOKESTATIC,
                Type.getInternalName(ExpressionEvaluationResult.class),
                "fromException",
                Type.getMethodDescriptor(Type.getType(ExpressionEvaluationResult.class), Type.getType(Throwable.class)),
                false);
        // eval_result
        visitor.visitInsn(ARETURN);

        context = context.getParent();

        visitor.visitTryCatchBlock(tryBlockBegin, tryBlockEnd, catchBlockBegin, null);

        processContextEnd(visitor, context);
        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compileStatement(MethodVisitor visitor, CompilerContext context, BoundStatementNode statement) {
        emitLineNumber(visitor, context, statement);
        switch (statement.getNodeType()) {
            case VARIABLE_DECLARATION -> compileVariableDeclaration(visitor, context, (BoundVariableDeclarationNode) statement);
            case ASSIGNMENT_STATEMENT -> compileAssignmentStatement(visitor, context, (BoundAssignmentStatementNode) statement);
            case AUGMENTED_ASSIGNMENT_STATEMENT -> compileAugmentedAssignmentStatement(visitor, context, (BoundAugmentedAssignmentStatementNode) statement);
            case EXPRESSION_STATEMENT -> compileExpressionStatement(visitor, context, (BoundExpressionStatementNode) statement);
            case IF_STATEMENT -> compileIfStatement(visitor, context, (BoundIfStatementNode) statement);
            case BLOCK_STATEMENT -> compileBlockStatement(visitor, context, (BoundBlockStatementNode) statement);
            case RETURN_STATEMENT -> compileReturnStatement(visitor, context, (BoundReturnStatementNode) statement);
            case FOR_LOOP_STATEMENT -> compileForLoopStatement(visitor, context, (BoundForLoopStatementNode) statement);
            case FOREACH_LOOP_STATEMENT -> compileForEachLoopStatement(visitor, context, (BoundForEachLoopStatementNode) statement);
            case WHILE_LOOP_STATEMENT -> compileWhileLoopStatement(visitor, context, (BoundWhileLoopStatementNode) statement);
            case BREAK_STATEMENT -> compileBreakStatement(visitor, context);
            case CONTINUE_STATEMENT -> compileContinueStatement(visitor, context);
            case EMPTY_STATEMENT -> compileEmptyStatement();
            case INCREMENT_STATEMENT, DECREMENT_STATEMENT -> compilePostfixStatement(visitor, context, (BoundPostfixStatementNode) statement);
            case TRY_STATEMENT -> compileTryStatement(visitor, context, (BoundTryStatementNode) statement);
            case THROW_STATEMENT -> compileThrowStatement(visitor, context, (BoundThrowStatementNode) statement);
            case SET_GENERATOR_STATE -> compileGoToGeneratorState(visitor, context, (BoundSetGeneratorStateNode) statement);
            case GENERATOR_AWAIT_TRANSITION -> compileGeneratorAwaitTransition(visitor, context, (BoundGeneratorAwaitTransitionNode) statement);
            case GENERATOR_RETURN -> compileGeneratorReturn(visitor, context, (BoundGeneratorReturnNode) statement);
            case GENERATOR_CONTINUE -> compileGeneratorContinue(visitor, context);
            case GENERATOR_JUMP -> compileGeneratorJump(visitor, context, (BoundGeneratorJumpNode) statement);
            case GENERATOR_RETHROW -> compileGeneratorRethrow(visitor, context);
            case GENERATOR_FORGET_EXCEPTION -> compileGeneratorForgetException(visitor, context);
            case GENERATOR_FINALLY_EXIT -> compileGeneratorFinallyExit(visitor, context, (BoundGeneratorFinallyExitNode) statement);
            case GENERATOR_PUSH_STATE -> compileGeneratorPushState(visitor, context, (BoundGeneratorPushStateNode) statement);
            case GENERATOR_POP_PENDING_FINALLY_STATE -> compileGeneratorPopPendingFinally(visitor, context, (BoundGeneratorPopPendingFinallyStateNode) statement);
            case GENERATOR_FINALLY_EPILOGUE -> compileGeneratorFinallyEpilogue(visitor, context, (BoundGeneratorFinallyEpilogueNode) statement);
            case GENERATOR_FINALLY_DISPATCH -> compileGeneratorFinallyDispatch(visitor, context);
            default -> throw new InternalException();
        }
    }

    private void compileVariableDeclaration(MethodVisitor visitor, CompilerContext context, BoundVariableDeclarationNode declaration) {
        if (declaration.expression != null) {
            compileExpression(visitor, context, declaration.expression);
        } else {
            if (declaration.type != null) {
                declaration.type.type.storeDefaultValue(visitor);
            } else {
                // generator code doesn't generate type nodes
                declaration.name.type.storeDefaultValue(visitor);
            }
        }

        Variable variable = declaration.name.symbolRef.asVariable();
        context.addLocalVariable(declaration.name.symbolRef);

        if (variable instanceof LocalVariable local) {
            context.setStackIndex(local);
        }

        variable.compileStore(context, visitor);
    }

    private void compileAssignmentStatement(MethodVisitor visitor, CompilerContext context, BoundAssignmentStatementNode assignment) {
        if (assignment.operator.operator == AssignmentOperator.ASSIGNMENT) {
            switch (assignment.left.getNodeType()) {
                case NAME_EXPRESSION -> {
                    compileExpression(visitor, context, assignment.right);
                    BoundNameExpressionNode name = (BoundNameExpressionNode) assignment.left;
                    Variable variable = name.symbolRef.asVariable();
                    variable.compileStore(context, visitor);
                }
                case INDEX_EXPRESSION -> {
                    BoundIndexExpressionNode indexExpression = (BoundIndexExpressionNode) assignment.left;
                    compileExpression(visitor, context, indexExpression.callee);
                    compileExpression(visitor, context, indexExpression.index);
                    compileExpression(visitor, context, assignment.right);
                    indexExpression.operation.compileSet(visitor);
                }
                case PROPERTY_ACCESS_EXPRESSION -> {
                    BoundPropertyAccessExpressionNode access = (BoundPropertyAccessExpressionNode) assignment.left;
                    compilePropertyStore(
                            visitor, context,
                            access.target,
                            () -> compileExpression(visitor, context, access.callee),
                            () -> compileExpression(visitor, context, assignment.right));
                }
                default -> throw new InternalException("Not implemented.");
            }
        } else {
            throw new InternalException("Should not happen.");
        }
    }

    private void compileAugmentedAssignmentStatement(MethodVisitor visitor, CompilerContext context, BoundAugmentedAssignmentStatementNode assignment) {
        if (assignment.assignmentOperator.operator == AssignmentOperator.NULL_COALESCING_ASSIGNMENT) {
            compileCoalescingAssignment(visitor, context.createChild(), assignment);
            return;
        }

        Runnable modify = () -> {
            BufferedMethodVisitor buffer = new BufferedMethodVisitor();
            compileExpression(buffer, context, assignment.right);
            assignment.operation.apply(visitor, buffer, context, assignment.left.type, assignment.right.type);
            if (SBoxedType.of(assignment.left.type) != null && assignment.operation.getResultType() instanceof SValueType value) {
                value.compileBoxing(visitor);
            }
        };
        switch (assignment.left.getNodeType()) {
            case NAME_EXPRESSION -> {
                compileExpression(visitor, context, assignment.left);
                modify.run();

                BoundNameExpressionNode name = (BoundNameExpressionNode) assignment.left;
                Variable variable = name.symbolRef.asVariable();
                variable.compileStore(context, visitor);
            }
            case INDEX_EXPRESSION -> {
                BoundIndexExpressionNode indexExpression = (BoundIndexExpressionNode) assignment.left;
                compileExpression(visitor, context, indexExpression.callee);
                compileExpression(visitor, context, indexExpression.index);
                StackHelper.duplicate2(visitor, indexExpression.callee.type, indexExpression.index.type);

                indexExpression.operation.compileGet(visitor);
                modify.run();

                indexExpression.operation.compileSet(visitor);
            }
            case PROPERTY_ACCESS_EXPRESSION -> {
                BoundPropertyAccessExpressionNode propertyAccess = (BoundPropertyAccessExpressionNode) assignment.left;
                compilePropertyLoadModifyStore(
                        visitor, context,
                        propertyAccess.target,
                        () -> compileExpression(visitor, context, propertyAccess.callee),
                        modify);
            }
            default -> throw new InternalException("Not implemented.");
        }
    }

    private void compileCoalescingAssignment(
            MethodVisitor visitor, CompilerContext context, BoundAugmentedAssignmentStatementNode assignment
    ) {
        BoundExpressionNode target = BoundAssignmentStatementNode.captureTarget(assignment.left, expression -> {
            LocalVariable local = new LocalVariable(expression.type);
            context.setStackIndex(local);
            compileExpression(visitor, context, expression);
            local.compileStore(context, visitor);
            return new BoundNameExpressionNode(local);
        });
        // Skip the store itself as well as the fallback. A setter may have side effects.
        Label end = new Label();
        compileExpression(visitor, context, target);
        visitor.visitJumpInsn(IFNONNULL, end);
        compileAssignmentStatement(visitor, context, new BoundAssignmentStatementNode(
                target, new BoundAssignmentOperatorNode(AssignmentOperator.ASSIGNMENT), assignment.right));
        visitor.visitLabel(end);
    }

    private void allocatePatternLocal(MethodVisitor visitor, CompilerContext context, SymbolRef ref) {
        // Captured patterns already have storage in the closure or async state.
        if (ref.get() instanceof LocalVariable local) {
            context.setStackIndex(local);
            context.addLocalVariable(ref);
            initVariableWithRawDefault(visitor, local);
        }
    }

    private void compileIfStatement(MethodVisitor visitor, CompilerContext context, BoundIfStatementNode statement) {
        // add fallthrough variables to parent context
        for (SymbolRef ref : statement.flow.fallthroughLocals()) {
            allocatePatternLocal(visitor, context, ref);
        }

        context = context.createChild();

        // add all possible flow variables
        for (SymbolRef ref : statement.flow.allLocals()) {
            if (statement.flow.fallthroughLocals().contains(ref)) {
                continue;
            }

            allocatePatternLocal(visitor, context, ref);
        }

        compileExpression(visitor, context, statement.condition);
        if (statement.elseStatement == null) {
            Label endLabel = new Label();
            visitor.visitJumpInsn(IFEQ, endLabel);
            compileStatement(visitor, context, statement.thenStatement);
            visitor.visitLabel(endLabel);
        } else {
            Label elseLabel = new Label();
            visitor.visitJumpInsn(IFEQ, elseLabel);
            compileStatement(visitor, context, statement.thenStatement);
            Label endLabel = new Label();
            visitor.visitJumpInsn(GOTO, endLabel);
            visitor.visitLabel(elseLabel);
            compileStatement(visitor, context, statement.elseStatement);
            visitor.visitLabel(endLabel);
        }
    }

    private void compileBlockStatement(MethodVisitor visitor, CompilerContext context, BoundBlockStatementNode statement) {
        context = createChildContext(visitor, context);
        compileStatements(visitor, context, statement.statements);
        processContextEnd(visitor, context);
    }

    private void compileReturnStatement(MethodVisitor visitor, CompilerContext context, BoundReturnStatementNode statement) {
        TryFinallyFrame tryFinally = context.getFrame().getClosestTryFinally();

        LocalVariable returnVariable = null;
        if (statement.expression != null) {
            compileExpression(visitor, context, statement.expression);
            if (tryFinally != null) {
                returnVariable = new LocalVariable(statement.expression.type);
                context.setStackIndex(returnVariable);
                returnVariable.compileStore(context, visitor);
            }
        }

        if (tryFinally != null) {
            compileFinallyBlocks(visitor, context, context.getFrame().getFunction());
            if (returnVariable != null) {
                returnVariable.compileLoad(context, visitor);
            }
        }

        if (statement.expression != null) {
            if (context.isGenericFunction() && context.getReturnType() instanceof SValueType valueType) {
                valueType.compileBoxing(visitor);
                visitor.visitInsn(ARETURN);
                return;
            }
        }

        visitor.visitInsn(context.getReturnType().getReturnInst());
    }

    private void compileForLoopStatement(MethodVisitor visitor, CompilerContext context, BoundForLoopStatementNode statement) {
        /*
            <init>
            begin:
            <exit>
            <body>
            continueLabel:
            <update>
            end:
        */

        Label beginLabel = new Label();
        Label continueLabel = new Label();
        Label endLabel = new Label();

        context = createChildContext(visitor, context, new LoopFrame(context.getFrame(), endLabel, continueLabel));

        if (statement.init != null) {
            compileStatement(visitor, context, statement.init);
        }

        visitor.visitLabel(beginLabel);

        if (statement.condition != null) {
            compileExpression(visitor, context, statement.condition);
            visitor.visitJumpInsn(IFEQ, endLabel);
        }

        compileStatement(visitor, context, statement.body);

        visitor.visitLabel(continueLabel);
        if (statement.update != null) {
            compileStatement(visitor, context, statement.update);
        }

        visitor.visitJumpInsn(GOTO, beginLabel);
        visitor.visitLabel(endLabel);

        processContextEnd(visitor, context);
    }

    private void compileForEachLoopStatement(MethodVisitor visitor, CompilerContext context, BoundForEachLoopStatementNode statement) {
        Label beginLabel = new Label();
        Label continueLabel = new Label();
        Label endLabel = new Label();

        context = createChildContext(visitor, context, new LoopFrame(context.getFrame(), endLabel, continueLabel));

        compileExpression(visitor, context, statement.iterable);

        LocalVariable variable = statement.name.symbolRef.asLocalVariable();
        context.addLocalVariable(statement.name.symbolRef);
        context.addLocalVariable(statement.index);
        context.addLocalVariable(statement.length);

        context.setStackIndex(variable);
        context.setStackIndex(statement.index.asLocalVariable());
        context.setStackIndex(statement.length.asLocalVariable());

        visitor.visitInsn(ICONST_0);
        statement.index.asLocalVariable().compileStore(context, visitor);

        visitor.visitInsn(DUP);
        visitor.visitInsn(ARRAYLENGTH);
        statement.length.asLocalVariable().compileStore(context, visitor);

        visitor.visitLabel(beginLabel);

        // index >= length -- GOTO end
        statement.index.asLocalVariable().compileLoad(context, visitor);
        statement.length.asLocalVariable().compileLoad(context, visitor);
        visitor.visitJumpInsn(IF_ICMPGE, endLabel);

        // variable = array[index]
        visitor.visitInsn(DUP);
        statement.index.asLocalVariable().compileLoad(context, visitor);
        visitor.visitInsn(variable.getType().getArrayLoadInst());
        variable.compileStore(context, visitor);

        // body
        compileStatement(visitor, context, statement.body);

        // index++
        visitor.visitLabel(continueLabel);
        visitor.visitIincInsn(statement.index.asLocalVariable().getStackIndex(), 1);

        visitor.visitJumpInsn(GOTO, beginLabel);
        visitor.visitLabel(endLabel);

        visitor.visitInsn(POP);

        processContextEnd(visitor, context);
    }

    private void compileWhileLoopStatement(MethodVisitor visitor, CompilerContext context, BoundWhileLoopStatementNode statement) {
        Label beginLabel = new Label();
        Label continueLabel = new Label();
        Label endLabel = new Label();

        context = context.createChild(new LoopFrame(context.getFrame(), endLabel, continueLabel));

        visitor.visitLabel(beginLabel);

        compileExpression(visitor, context, statement.condition);
        visitor.visitJumpInsn(IFEQ, endLabel);

        compileStatement(visitor, context, statement.body);

        visitor.visitLabel(continueLabel);

        visitor.visitJumpInsn(GOTO, beginLabel);
        visitor.visitLabel(endLabel);

        processContextEnd(visitor, context);
    }

    private void compileBreakStatement(MethodVisitor visitor, CompilerContext context) {
        Frame current = context.getFrame();
        LoopFrame loop = current.getClosestLoop();
        if (loop == null) {
            throw new InternalException();
        }

        compileFinallyBlocks(visitor, context, loop);
        visitor.visitJumpInsn(GOTO, loop.breakLabel);
    }

    private void compileContinueStatement(MethodVisitor visitor, CompilerContext context) {
        Frame current = context.getFrame();
        LoopFrame loop = current.getClosestLoop();
        if (loop == null) {
            throw new InternalException();
        }

        compileFinallyBlocks(visitor, context, loop);
        visitor.visitJumpInsn(GOTO, loop.continueLabel);
    }

    private void compileEmptyStatement() {}

    private void compilePostfixStatement(MethodVisitor visitor, CompilerContext context, BoundPostfixStatementNode statement) {
        switch (statement.expression.getNodeType()) {
            case NAME_EXPRESSION -> {
                BoundNameExpressionNode name = (BoundNameExpressionNode) statement.expression;
                compileExpression(visitor, context, statement.expression);
                statement.operation.apply(visitor);
                Variable variable = name.symbolRef.asVariable();
                variable.compileStore(context, visitor);
            }
            case INDEX_EXPRESSION -> {
                BoundIndexExpressionNode indexExpression = (BoundIndexExpressionNode) statement.expression;
                compileExpression(visitor, context, indexExpression.callee);
                compileExpression(visitor, context, indexExpression.index);
                StackHelper.duplicate2(visitor, indexExpression.callee.type, indexExpression.index.type);
                indexExpression.operation.compileGet(visitor);
                statement.operation.apply(visitor);
                indexExpression.operation.compileSet(visitor);
            }
            case PROPERTY_ACCESS_EXPRESSION -> {
                BoundPropertyAccessExpressionNode propertyExpression = (BoundPropertyAccessExpressionNode) statement.expression;
                compilePropertyLoadModifyStore(
                        visitor, context,
                        propertyExpression.target,
                        () -> compileExpression(visitor, context, propertyExpression.callee),
                        () -> statement.operation.apply(visitor));
            }
            default -> throw new InternalException();
        }
    }

    private void compileExpressionStatement(MethodVisitor visitor, CompilerContext context, BoundExpressionStatementNode statement) {
        compileExpression(visitor, context, statement.expression);
        if (!statement.expression.type.equals(SVoidType.instance)) {
            if (statement.expression.type.isJvmCategoryOneComputationalType()) {
                visitor.visitInsn(POP);
            } else {
                visitor.visitInsn(POP2);
            }
        }
    }

    private void compileTryStatement(MethodVisitor visitor, CompilerContext context, BoundTryStatementNode statement) {
        if (statement.finallyBlock == null) {
            assert statement.catchBlock != null;
            compileTryCatch(visitor, context, statement.block, statement.catchBlock, statement.exceptionSymbol);
        } else if (statement.catchBlock == null) {
            compileTryFinally(visitor, context, statement.block, statement.finallyBlock);
        } else {
            compileTryCatchFinally(visitor, context, statement.block, statement.catchBlock, statement.exceptionSymbol, statement.finallyBlock);
        }
    }

    private void compileTryCatch(
            MethodVisitor visitor,
            CompilerContext context,
            BoundBlockStatementNode tryBlock,
            BoundBlockStatementNode catchBlock,
            @Nullable BoundSymbolNode exceptionSymbol
    ) {
        Label tryBlockBegin = new Label();
        Label tryBlockEnd = new Label();
        Label catchBlockBegin = new Label();
        Label end = new Label();

        visitor.visitLabel(tryBlockBegin);
        visitor.visitInsn(NOP); // this is required because empty try-block will not compile
        compileBlockStatement(visitor, context, tryBlock);
        visitor.visitLabel(tryBlockEnd);

        visitor.visitJumpInsn(GOTO, end);

        visitor.visitLabel(catchBlockBegin);

        context = context.createChild();
        LocalVariable exceptionVariable = exceptionSymbol != null ?
                exceptionSymbol.symbolRef.asLocalVariable() :
                new LocalVariable(SType.fromJavaType(Throwable.class));
        context.setStackIndex(exceptionVariable);
        exceptionVariable.compileStore(context, visitor);

        context = context.createChild(new TryCatchFrame(context.getFrame(), exceptionVariable));
        compileBlockStatement(visitor, context, catchBlock);
        visitor.visitJumpInsn(GOTO, end);

        visitor.visitLabel(end);

        visitor.visitTryCatchBlock(tryBlockBegin, tryBlockEnd, catchBlockBegin, null);
    }

    private void compileTryFinally(MethodVisitor visitor, CompilerContext context, BoundBlockStatementNode tryBlock, BoundBlockStatementNode finallyBlock) {
        Label tryBlockBegin = new Label();
        Label tryBlockEnd = new Label();
        Label catchBlockBegin = new Label();
        Label end = new Label();

        visitor.visitLabel(tryBlockBegin);
        visitor.visitInsn(NOP); // this is required because empty try-block will not compile
        compileBlockStatement(
                visitor,
                context.createChild(new TryFinallyFrame(context.getFrame(), finallyBlock)),
                tryBlock);
        visitor.visitLabel(tryBlockEnd);

        // normal path, run finally-block after try-block
        compileBlockStatement(visitor, context.createChild(), finallyBlock);
        visitor.visitJumpInsn(GOTO, end);

        visitor.visitLabel(catchBlockBegin);
        context = context.createChild();
        LocalVariable exceptionVariable = new LocalVariable(SType.fromJavaType(Throwable.class));
        context.setStackIndex(exceptionVariable);
        exceptionVariable.compileStore(context, visitor);      // save exception into variable
        compileBlockStatement(visitor, context, finallyBlock); // run finally
        exceptionVariable.compileLoad(context, visitor);       // load exception from variable
        visitor.visitInsn(ATHROW);                             // rethrow

        visitor.visitLabel(end);

        visitor.visitTryCatchBlock(tryBlockBegin, tryBlockEnd, catchBlockBegin, null);
    }

    private void compileTryCatchFinally(
            MethodVisitor visitor,
            CompilerContext context,
            BoundBlockStatementNode tryBlock,
            BoundBlockStatementNode catchBlock,
            @Nullable BoundSymbolNode exceptionSymbol,
            BoundBlockStatementNode finallyBlock
    ) {
        Label tryBlockBegin = new Label();
        Label tryBlockEnd = new Label();
        Label catchBlockBegin = new Label();
        Label catchInnerTryBlockBegin = new Label();
        Label catchInnerTryBlockEnd = new Label();
        Label catchInnerCatchBlockBegin = new Label();
        Label end = new Label();

        // main try-block: begin
        visitor.visitLabel(tryBlockBegin);
        visitor.visitInsn(NOP); // this is required because empty try-block will not compile
        compileBlockStatement(
                visitor,
                context.createChild(new TryFinallyFrame(context.getFrame(), finallyBlock)),
                tryBlock);
        visitor.visitLabel(tryBlockEnd);
        // main try-block: end

        // run finally-block after try-block
        compileBlockStatement(visitor, context.createChild(), finallyBlock);
        visitor.visitJumpInsn(GOTO, end);

        // main catch-block: begin
        visitor.visitLabel(catchBlockBegin);
        visitor.visitLabel(catchInnerTryBlockBegin);

        context = context.createChild();
        LocalVariable exceptionVariable = exceptionSymbol != null ?
                exceptionSymbol.symbolRef.asLocalVariable() :
                new LocalVariable(SType.fromJavaType(Throwable.class));
        context.setStackIndex(exceptionVariable);
        exceptionVariable.compileStore(context, visitor);

        context = context.createChild(new TryCatchFrame(context.getFrame(), exceptionVariable));
        compileBlockStatement(
                visitor,
                context.createChild(new TryFinallyFrame(context.getFrame(), finallyBlock)),
                catchBlock);
        context = context.getParent();
        context = context.getParent();

        visitor.visitLabel(catchInnerTryBlockEnd);
        // main catch-block: end

        // run finally-block after catch-block
        compileBlockStatement(visitor, context.createChild(), finallyBlock);
        visitor.visitJumpInsn(GOTO, end);

        // inner catch-block for main catch-block
        visitor.visitLabel(catchInnerCatchBlockBegin);
        context = context.createChild();

        LocalVariable catchBlockExceptionVariable = new LocalVariable(SType.fromJavaType(Throwable.class));
        context.setStackIndex(catchBlockExceptionVariable);
        catchBlockExceptionVariable.compileStore(context, visitor);

        compileBlockStatement(visitor, context.createChild(), finallyBlock);

        catchBlockExceptionVariable.compileLoad(context, visitor);
        visitor.visitInsn(ATHROW);

        visitor.visitLabel(end);

        visitor.visitTryCatchBlock(catchInnerTryBlockBegin, catchInnerTryBlockEnd, catchInnerCatchBlockBegin, null);
        visitor.visitTryCatchBlock(tryBlockBegin, tryBlockEnd, catchBlockBegin, null);
    }

    private void compileThrowStatement(MethodVisitor visitor, CompilerContext context, BoundThrowStatementNode statement) {
        if (statement.expression != null) {
            compileExpression(visitor, context, statement.expression);
            visitor.visitInsn(ATHROW);
        } else {
            TryCatchFrame tryCatchFrame = context.getFrame().getClosestTryCatch();
            if (tryCatchFrame == null) {
                throw new InternalException();
            }

            tryCatchFrame.exceptionVariable.compileLoad(context, visitor);
            visitor.visitInsn(ATHROW);
        }
    }

    private void compileStatements(MethodVisitor visitor, CompilerContext context, List<BoundStatementNode> statements) {
        for (BoundStatementNode statement : statements) {
            compileStatement(visitor, context, statement);
        }
    }

    private void compileStatementList(MethodVisitor visitor, CompilerContext context, BoundStatementsListNode node) {
        if (!node.lifted.isEmpty()) {
            compileClosureClass(visitor, context, node.lifted);
        }
        for (BoundVariableDeclarationNode declaration : node.prepend) {
            compileVariableDeclaration(visitor, context, declaration);
        }
        compileStatements(visitor, context, node.statements);
    }

    private void compileClosureClass(MethodVisitor parentVisitor, CompilerContext parentContext, List<LiftedVariable> variables) {
        String name = "com/zergatul/scripting/dynamic/DynamicClosure_" + parentContext.getNextUniqueIndex();
        ClassWriter writer = parentContext.createClassWriter(
                CLASS_FILE_VERSION,
                ACC_PUBLIC,
                name,
                Type.getInternalName(Object.class),
                null);
        emitSourceFile(writer);

        buildEmptyConstructor(writer);

        String[] fieldNames = new String[variables.size()];
        for (int i = 0; i < variables.size(); i++) {
            fieldNames[i] = variables.get(i).getName();
            if (fieldNames[i] == null) {
                fieldNames[i] = "lifted";
            }
        }
        uniquify(fieldNames);

        for (int i = 0; i < variables.size(); i++) {
            LiftedVariable variable = variables.get(i);
            variable.setField(name, fieldNames[i]);
            writer.visitField(ACC_PUBLIC, fieldNames[i], variable.getType().getDescriptor(), null, null);
        }

        writer.visitEnd();

        byte[] bytecode = writer.toByteArray();
        saveClassFile(name, bytecode);

        Class<?> closureClass = parentContext.defineClass(name.replace('/', '.'), bytecode);

        // create instance of closure class
        parentVisitor.visitTypeInsn(NEW, name);
        parentVisitor.visitInsn(DUP);
        parentVisitor.visitMethodInsn(
                INVOKESPECIAL,
                name,
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);

        SymbolRef closureRef = parentContext.addLocalVariable(null, SType.fromJavaType(closureClass), null);
        parentContext.setStackIndex(closureRef.asLocalVariable());
        closureRef.asVariable().compileStore(parentContext, parentVisitor);

        for (LiftedVariable lifted : variables) {
            lifted.setClosure(closureRef.asLocalVariable());

            if (lifted.getUnderlying() instanceof LocalParameter parameter) {
                parameter.compileLoad(parentContext, parentVisitor);
                lifted.compileStore(parentContext, parentVisitor);
            }
        }
    }

    private void uniquify(String[] array) {
        if (array.length <= 1) {
            return;
        }

        List<List<Integer>> copies = new ArrayList<>();
        boolean[] used = new boolean[array.length];
        while (true) {
            copies.clear();
            Arrays.fill(used, false);
            for (int i1 = 0; i1 < array.length - 1; i1++) {
                if (used[i1]) {
                    continue;
                }

                List<Integer> current = new ArrayList<>();
                current.add(i1);
                for (int i2 = i1 + 1; i2 < array.length; i2++) {
                    if (!used[i2] && array[i1].equals(array[i2])) {
                        current.add(i2);
                    }
                }
                if (current.size() > 1) {
                    copies.add(current);
                    for (int index : current) {
                        used[index] = true;
                    }
                }
            }
            if (copies.isEmpty()) {
                return;
            }
            for (List<Integer> copy : copies) {
                for (int i = 0; i < copy.size(); i++) {
                    array[copy.get(i)] += "_" + i;
                }
            }
        }
    }

    private void compileAsyncBoundStatementList(
            MethodVisitor parentVisitor,
            ClassWriter ownerWriter,
            String ownerClassName,
            CompilerContext context,
            BoundStatementsListNode node
    ) {
        for (BoundVariableDeclarationNode declaration : node.prepend) {
            if (declaration.name.getSymbol() instanceof ExternalParameter parameter) {
                LiftedVariable lifted = new LiftedVariable(parameter);
                declaration.name.symbolRef.set(lifted);
            }
        }

        BinderTreeGenerator generator = new BinderTreeGenerator();
        generator.generate(node);

        int asyncIndex = context.getNextUniqueIndex();
        String name = "com/zergatul/scripting/dynamic/DynamicAsyncStateMachine_" + asyncIndex;
        String sourceMethodName = context.getSourceMethodName();
        if (sourceMethodName == null) {
            throw new InternalException("Source method name is not set.");
        }
        String nextMethodName = sourceMethodName + "$async$next$" + asyncIndex;
        String nextMethodDescriptor = Type.getMethodDescriptor(
                Type.getType(CompletableFuture.class),
                Type.getType(Object.class));
        String nextImplementationDescriptor = Type.getMethodDescriptor(
                Type.getType(CompletableFuture.class),
                Type.getObjectType(name),
                Type.getType(Object.class));
        ClassWriter writer = context.createClassWriter(
                CLASS_FILE_VERSION,
                ACC_PUBLIC,
                name,
                Type.getInternalName(Object.class),
                null);
        emitSourceFile(writer);

        // state field
        writer.visitField(ACC_SYNTHETIC, "state", Type.getDescriptor(int.class), null, null);

        // exception field
        writer.visitField(ACC_SYNTHETIC, "exception", Type.getDescriptor(Throwable.class), null, null);

        // cancellation token field
        writer.visitField(
                ACC_PRIVATE | ACC_FINAL | ACC_SYNTHETIC,
                CANCELLATION_TOKEN_FIELD_NAME,
                Type.getDescriptor(AsyncCancellationToken.class),
                null,
                null);

        if (generator.hasFinallyBlocks()) {
            writer.visitField(ACC_SYNTHETIC, HAS_PENDING_RETURN_FIELD_NAME, Type.getDescriptor(boolean.class), null, null);
            writer.visitField(ACC_SYNTHETIC, "result", Type.getDescriptor(Object.class), null, null);
        }

        if (generator.hasPendingJump()) {
            writer.visitField(ACC_SYNTHETIC, HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class), null, null);
            writer.visitField(ACC_SYNTHETIC, JUMP_STATE_FIELD_NAME, Type.getDescriptor(int.class), null, null);
        }

        if (generator.getMaxInternalFrames() > 0) {
            writer.visitField(ACC_SYNTHETIC, FRAMES_COUNT_FIELD_NAME, Type.getDescriptor(int.class), null, null);
            for (int i = 0; i < generator.getMaxInternalFrames(); i++) {
                writer.visitField(ACC_SYNTHETIC, FRAME_TYPE_FIELD_NAME + i, Type.getDescriptor(int.class), null, null);
                writer.visitField(ACC_SYNTHETIC, FRAME_STATE_FIELD_NAME + i, Type.getDescriptor(int.class), null, null);
            }
        }

        // lifted variables
        LiftedVariablesVisitor treeVisitor = new LiftedVariablesVisitor();
        LocalParameterVisitor parameterVisitor = new LocalParameterVisitor();
        for (BoundVariableDeclarationNode declaration : node.prepend) {
            declaration.accept(treeVisitor);
        }
        for (StateBoundary boundary : generator.boundaries) {
            for (BoundStatementNode statement : boundary.statements) {
                statement.accept(treeVisitor);
                statement.accept(parameterVisitor);
            }
        }
        if (context.isClassMethod()) {
            // Base calls do not contain a BoundThisExpressionNode, but the owner-side async step
            // still needs the original receiver for invokespecial.
            parameterVisitor.ensureThisLocalVariable(context.getClassType());
        }

        List<LiftedVariable> variables = new ArrayList<>();
        variables.addAll(treeVisitor.getVariables());
        variables.addAll(parameterVisitor.getParameters());

        String[] fieldNames = new String[variables.size()];
        for (int i = 0; i < fieldNames.length; i++) {
            String varName = variables.get(i).getName();
            fieldNames[i] = varName != null ? varName : "lifted";
        }
        uniquify(fieldNames);
        for (int i = 0; i < variables.size(); i++) {
            LiftedVariable variable = variables.get(i);
            variable.setField(name, fieldNames[i]);
            writer.visitField(ACC_PUBLIC, fieldNames[i], variable.getType().getDescriptor(), null, null);
        }

        // build constructor
        SType[] ctorParameters1 = new SType[parameterVisitor.getParameters().size()];
        Type[] ctorParameters2 = new Type[parameterVisitor.getParameters().size()];
        for (int i = 0; i < ctorParameters1.length; i++) {
            ctorParameters1[i] = parameterVisitor.getParameters().get(i).getType();
            ctorParameters2[i] = Type.getType(ctorParameters1[i].getDescriptor());
        }
        int[] indexes = StackHelper.buildStackIndexes(ctorParameters1);
        MethodVisitor constructorVisitor = writer.visitMethod(ACC_PUBLIC, "<init>", Type.getMethodDescriptor(Type.VOID_TYPE, ctorParameters2), null, null);
        constructorVisitor.visitCode();
        constructorVisitor.visitVarInsn(ALOAD, 0);
        constructorVisitor.visitMethodInsn(INVOKESPECIAL, Type.getInternalName(Object.class), "<init>", Type.getMethodDescriptor(Type.VOID_TYPE), false);
        // this.cancellationToken = new AsyncCancellationToken();
        constructorVisitor.visitVarInsn(ALOAD, 0);
        constructorVisitor.visitTypeInsn(NEW, Type.getInternalName(AsyncCancellationToken.class));
        constructorVisitor.visitInsn(DUP);
        constructorVisitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(AsyncCancellationToken.class),
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);
        constructorVisitor.visitFieldInsn(
                PUTFIELD,
                name,
                CANCELLATION_TOKEN_FIELD_NAME,
                Type.getDescriptor(AsyncCancellationToken.class));
        //
        for (int i = 0; i < indexes.length; i++) {
            constructorVisitor.visitVarInsn(ALOAD, 0); // this
            constructorVisitor.visitVarInsn(ctorParameters1[i].getLoadInst(), indexes[i]);
            LiftedVariable lifted = parameterVisitor.getParameters().get(i);
            constructorVisitor.visitFieldInsn(PUTFIELD, lifted.getClassName(), lifted.getFieldName(), lifted.getType().getDescriptor());
        }
        //
        constructorVisitor.visitInsn(RETURN);
        constructorVisitor.visitMaxs(0, 0);
        constructorVisitor.visitEnd();

        // State-machine callbacks enter through this method. The implementation is emitted on the
        // lexical owner so JVM access checks use the class where the async method was declared.
        MethodVisitor nextMethodVisitor = writer.visitMethod(
                ACC_PUBLIC,
                "next",
                nextMethodDescriptor,
                null,
                null);
        nextMethodVisitor.visitCode();

        // this.cancellationToken.isCancelled() ? this.cancellationToken.cancelledFuture() : this.cancellationToken.wrap(...);
        Label notCancelled = new Label();
        nextMethodVisitor.visitVarInsn(ALOAD, 0);
        nextMethodVisitor.visitFieldInsn(
                GETFIELD,
                name,
                CANCELLATION_TOKEN_FIELD_NAME,
                Type.getDescriptor(AsyncCancellationToken.class));
        nextMethodVisitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(AsyncCancellationToken.class),
                "isCancelled",
                Type.getMethodDescriptor(Type.BOOLEAN_TYPE),
                false);
        nextMethodVisitor.visitJumpInsn(IFEQ, notCancelled);
        nextMethodVisitor.visitVarInsn(ALOAD, 0);
        nextMethodVisitor.visitFieldInsn(
                GETFIELD,
                name,
                CANCELLATION_TOKEN_FIELD_NAME,
                Type.getDescriptor(AsyncCancellationToken.class));
        nextMethodVisitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(AsyncCancellationToken.class),
                "cancelledFuture",
                Type.getMethodDescriptor(Type.getType(CompletableFuture.class)),
                false);
        nextMethodVisitor.visitInsn(ARETURN);

        nextMethodVisitor.visitLabel(notCancelled);
        nextMethodVisitor.visitVarInsn(ALOAD, 0);
        nextMethodVisitor.visitFieldInsn(
                GETFIELD,
                name,
                CANCELLATION_TOKEN_FIELD_NAME,
                Type.getDescriptor(AsyncCancellationToken.class));

        nextMethodVisitor.visitVarInsn(ALOAD, 0);
        nextMethodVisitor.visitVarInsn(ALOAD, 1);
        nextMethodVisitor.visitMethodInsn(
                INVOKESTATIC,
                ownerClassName,
                nextMethodName,
                nextImplementationDescriptor,
                false);
        nextMethodVisitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(AsyncCancellationToken.class),
                "wrap",
                Type.getMethodDescriptor(Type.getType(CompletableFuture.class), Type.getType(CompletableFuture.class)),
                false);
        nextMethodVisitor.visitInsn(ARETURN);
        nextMethodVisitor.visitMaxs(0, 0);
        nextMethodVisitor.visitEnd();

        nextMethodVisitor = ownerWriter.visitMethod(
                ACC_STATIC | ACC_SYNTHETIC,
                nextMethodName,
                nextImplementationDescriptor,
                null,
                null);
        nextMethodVisitor.visitCode();

        Map<StateBoundary, Integer> stateMap = new HashMap<>();
        for (int i = 0; i < generator.boundaries.size(); i++) {
            // -1 state = global catch state
            stateMap.put(generator.boundaries.get(i), i - 1);
        }

        CompilerContext nextMethodContext = context.createAsyncStateMachineMethod(SType.fromJavaType(CompletableFuture.class));

        Label loop = new Label();
        nextMethodContext.setAsyncContext(new AsyncStateMachineContext.Builder()
                .setClassName(name)
                .setStatesMap(stateMap)
                .setContinueLabel(loop)
                .setPendingReturn(generator.hasFinallyBlocks())
                .setPendingJump(generator.hasPendingJump())
                .build());

        if (parameterVisitor.hasThisLocalVariable()) {
            nextMethodContext.setAsyncThisFieldName(parameterVisitor.getParameters().getFirst().getFieldName());
        }
        LocalVariable parameter = nextMethodContext.addLocalParameter("@result", SJavaObject.instance, null);
        nextMethodContext.setStackIndex(parameter);

        // closure reference
        SymbolRef closureRef = nextMethodContext.addLocalVariable(null, new SLazyClassType(name), null);
        closureRef.asLocalVariable().setStackIndex(0);
        for (LiftedVariable lifted : variables) {
            lifted.setClosure(closureRef.asLocalVariable());
        }

        nextMethodVisitor.visitLabel(loop);

        nextMethodVisitor.visitVarInsn(ALOAD, 0);
        nextMethodVisitor.visitFieldInsn(GETFIELD, name, "state", Type.getDescriptor(int.class));

        Label defaultLabel = new Label();
        int[] keys = new int[generator.boundaries.size()];
        Label[] labels = new Label[generator.boundaries.size()];
        for (int i = 0; i < generator.boundaries.size(); i++) {
            keys[i] = stateMap.get(generator.boundaries.get(i));
            labels[i] = generator.boundaries.get(i).label;
        }
        nextMethodVisitor.visitLookupSwitchInsn(defaultLabel, keys, labels);

        for (StateBoundary boundary : generator.boundaries) {
            nextMethodVisitor.visitLabel(boundary.label);

            // main catch state
            if (boundary.isMainCatch) {
                // this.state = -2;
                compileGeneratorInvalidState(nextMethodVisitor, nextMethodContext);
                // return CompletableFuture.failedFuture(this.exception);
                nextMethodVisitor.visitVarInsn(ALOAD, 0);
                nextMethodVisitor.visitFieldInsn(
                        GETFIELD,
                        name,
                        "exception",
                        Type.getDescriptor(Throwable.class));
                nextMethodVisitor.visitMethodInsn(
                        INVOKESTATIC,
                        Type.getInternalName(CompletableFuture.class),
                        "failedFuture",
                        Type.getMethodDescriptor(Type.getType(CompletableFuture.class), Type.getType(Throwable.class)),
                        false);
                nextMethodVisitor.visitInsn(ARETURN);
                continue;
            }

            boolean genTryCatch = boundary.catchState != null;
            Label tryBeginLabel = new Label();
            Label tryEndLabel = new Label();

            if (genTryCatch) {
                nextMethodVisitor.visitLabel(tryBeginLabel);
            }

            for (BoundStatementNode statement : boundary.statements) {
                compileStatement(nextMethodVisitor, nextMethodContext, statement);
            }
            if (boundary.statements.isEmpty() || boundary.statements.getLast().getNodeType() != BoundNodeType.RETURN_STATEMENT) {
                nextMethodVisitor.visitJumpInsn(GOTO, loop);
            }

            if (genTryCatch) {
                nextMethodVisitor.visitLabel(tryEndLabel);

                // this.exception = throwable
                nextMethodVisitor.visitVarInsn(ALOAD, 0);
                nextMethodVisitor.visitInsn(SWAP);
                nextMethodVisitor.visitFieldInsn(PUTFIELD, name, "exception", Type.getDescriptor(Throwable.class));

                // this.hasPendingReturn = false
                if (generator.hasFinallyBlocks()) {
                    nextMethodVisitor.visitVarInsn(ALOAD, 0);
                    nextMethodVisitor.visitLdcInsn(false);
                    nextMethodVisitor.visitFieldInsn(PUTFIELD, name, HAS_PENDING_RETURN_FIELD_NAME, Type.getDescriptor(boolean.class));
                }

                // this.hasPendingJump = false
                if (generator.hasPendingJump()) {
                    nextMethodVisitor.visitVarInsn(ALOAD, 0);
                    nextMethodVisitor.visitLdcInsn(false);
                    nextMethodVisitor.visitFieldInsn(PUTFIELD, name, HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));
                }

                // this.pendingFinallyStatesCount = 0
//                if (generator.getMaxStackFrames() > 0) {
//                    nextMethodVisitor.visitVarInsn(ALOAD, 0);
//                    nextMethodVisitor.visitInsn(ICONST_0);
//                    nextMethodVisitor.visitFieldInsn(PUTFIELD, name, "pendingFinallyStatesCount", Type.getDescriptor(int.class));
//                }

                // this.state = ...
                nextMethodVisitor.visitVarInsn(ALOAD, 0);
                nextMethodVisitor.visitLdcInsn(stateMap.get(boundary.catchState));
                nextMethodVisitor.visitFieldInsn(PUTFIELD, name, "state", Type.getDescriptor(int.class));

                // break
                nextMethodVisitor.visitJumpInsn(GOTO, loop);

                nextMethodVisitor.visitTryCatchBlock(tryBeginLabel, tryEndLabel, tryEndLabel, null);
            }
        }

        nextMethodVisitor.visitLabel(defaultLabel);
        nextMethodVisitor.visitTypeInsn(NEW, Type.getInternalName(AsyncStateMachineException.class));
        nextMethodVisitor.visitInsn(DUP);
        nextMethodVisitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(AsyncStateMachineException.class),
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);
        nextMethodVisitor.visitInsn(ATHROW);

        nextMethodVisitor.visitJumpInsn(GOTO, loop);

        nextMethodVisitor.visitMaxs(0, 0);
        nextMethodVisitor.visitEnd();

        compileAwaitTransitionMethod(writer, name, generator.hasFinallyBlocks(), generator.hasPendingJump());
        if (generator.getMaxInternalFrames() > 0) {
            compilePushState(writer, name, generator.getMaxInternalFrames());
            compileHasFinallyFrame(writer, name, generator.getMaxInternalFrames(), generator.hasPendingJump());
            if (generator.hasPendingJump()) {
                compileHasFinallyFrameBeforeState(writer, name, generator.getMaxInternalFrames());
            }
            compilePeekPendingFinallyState(writer, name, generator.getMaxInternalFrames());
            compilePopPendingFinallyState(writer, name, generator.getMaxInternalFrames());
        }

        writer.visitEnd();

        byte[] bytecode = writer.toByteArray();
        saveClassFile(name, bytecode);

        context.defineClass(name.replace('/', '.'), bytecode);

        /**/
        parentVisitor.visitTypeInsn(NEW, name);
        parentVisitor.visitInsn(DUP);
        for (LiftedVariable lifted : parameterVisitor.getParameters()) {
            LocalVariable local = lifted.getUnderlying();
            local.compileLoad(context, parentVisitor);
        }
        parentVisitor.visitMethodInsn(
                INVOKESPECIAL,
                name,
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE, ctorParameters2),
                false);

        for (BoundVariableDeclarationNode declaration : node.prepend) {
            if (declaration.expression instanceof BoundStackLoadNode load) {
                if (declaration.name.getSymbol() instanceof LiftedVariable lifted) {
                    int index = variables.indexOf(lifted);
                    if (index < 0) {
                        throw new InternalException();
                    }
                    parentVisitor.visitInsn(DUP); // dup async state machine
                    compileStackLoad(parentVisitor, load);
                    parentVisitor.visitFieldInsn(PUTFIELD, lifted.getClassName(), lifted.getFieldName(), Type.getDescriptor(lifted.getType().getJavaClass()));
                } else {
                    throw new InternalException(); // all should be lifted!
                }
            } else {
                throw new InternalException();
            }
        }

        parentVisitor.visitInsn(ACONST_NULL);
        parentVisitor.visitMethodInsn(
                INVOKEVIRTUAL,
                name,
                "next",
                nextMethodDescriptor,
                false);
        parentVisitor.visitInsn(ARETURN);
    }

    private void compileAwaitTransitionMethod(ClassWriter classWriter, String classInternalName, boolean hasFinallyBlocks, boolean hasPendingJump) {
        MethodVisitor mv = classWriter.visitMethod(
                ACC_SYNTHETIC,
                AWAIT_TRANSITION_METHOD_NAME,
                "(Ljava/util/concurrent/CompletableFuture;II)Ljava/util/concurrent/CompletableFuture;",
                "(Ljava/util/concurrent/CompletableFuture<*>;II)Ljava/util/concurrent/CompletableFuture<Ljava/lang/Object;>;",
                null);
        mv.visitCode();

        Label methodStart = null;
        if (parameters.shouldEmitVariableNames()) {
            mv.visitLabel(methodStart = new Label());
        }

        // this.cancellationToken.setAwaited(f);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(
                GETFIELD,
                classInternalName,
                CANCELLATION_TOKEN_FIELD_NAME,
                Type.getDescriptor(AsyncCancellationToken.class));
        mv.visitVarInsn(ALOAD, 1);
        mv.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(AsyncCancellationToken.class),
                "setAwaited",
                Type.getMethodDescriptor(Type.VOID_TYPE, Type.getType(CompletableFuture.class)),
                false);

        mv.visitVarInsn(ALOAD, 1); // f

        // push captured args: this, resumeState, catchState
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ILOAD, 2);
        mv.visitVarInsn(ILOAD, 3);

        Handle bsm = new Handle(
                H_INVOKESTATIC,
                "java/lang/invoke/LambdaMetafactory",
                "metafactory",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
                false
        );

        Type samMethodType = Type.getType("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;");

        // --- CORRECTION 1: Update Handle Descriptor ---
        // Order: (CapturedArgs..., SAMArgs...)
        // Note: 'this' is implied by INVOKESPECIAL, so it is NOT in the descriptor args
        // Args: (int resumeState, int catchState, Object val, Object ex)
        Handle impl = new Handle(
                H_INVOKESPECIAL,
                classInternalName,
                "lambda$await$0",
                "(IILjava/lang/Object;Ljava/lang/Object;)Ljava/util/concurrent/CompletableFuture;",
                false
        );

        Type instantiatedMethodType = Type.getType("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/util/concurrent/CompletableFuture;");

        mv.visitInvokeDynamicInsn(
                "apply",
                "(L" + classInternalName + ";II)Ljava/util/function/BiFunction;",
                bsm,
                samMethodType,
                impl,
                instantiatedMethodType);

        mv.visitMethodInsn(
                INVOKEVIRTUAL,
                "java/util/concurrent/CompletableFuture",
                "handle",
                "(Ljava/util/function/BiFunction;)Ljava/util/concurrent/CompletableFuture;",
                false);

        // .thenCompose(Function.identity())
        mv.visitMethodInsn(INVOKESTATIC, "java/util/function/Function", "identity", "()Ljava/util/function/Function;", true);
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/util/concurrent/CompletableFuture", "thenCompose", "(Ljava/util/function/Function;)Ljava/util/concurrent/CompletableFuture;", false);

        mv.visitInsn(ARETURN);

        if (parameters.shouldEmitVariableNames()) {
            Label methodEnd = new Label();
            mv.visitLabel(methodEnd);
            mv.visitLocalVariable(
                    "future",
                    Type.getDescriptor(CompletableFuture.class),
                    "Ljava/util/concurrent/CompletableFuture<*>",
                    methodStart,
                    methodEnd,
                    1);
            mv.visitLocalVariable(
                    "resumeState",
                    Type.getDescriptor(int.class),
                    null,
                    methodStart,
                    methodEnd,
                    2);
            mv.visitLocalVariable(
                    "catchState",
                    Type.getDescriptor(int.class),
                    null,
                    methodStart,
                    methodEnd,
                    3);
        }

        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // ---------------------------------------------------------------------
        // 2) Implementation Method
        //    NEW Signature: (int resumeState, int catchState, Object val, Object ex)
        // ---------------------------------------------------------------------
        MethodVisitor lm = classWriter.visitMethod(
                ACC_PRIVATE | ACC_SYNTHETIC,
                "lambda$await$0",
                "(IILjava/lang/Object;Ljava/lang/Object;)Ljava/util/concurrent/CompletableFuture;",
                null,
                null);
        lm.visitCode();

        Label methodStart2 = null;
        if (parameters.shouldEmitVariableNames()) {
            lm.visitLabel(methodStart2 = new Label());
        }

        // --- CORRECTION 2: Update Local Variable Indices ---
        /*
         * 0 = this (Receiver)
         * 1 = resumeState (Captured int)
         * 2 = catchState (Captured int)
         * 3 = val (SAM Object)
         * 4 = ex (SAM Object)
         */

        Label success = new Label();

        // if (ex == null) -> (ex is now at 4)
        lm.visitVarInsn(ALOAD, 4);
        lm.visitJumpInsn(IFNULL, success);

        // this.exception = (Throwable) ex;
        lm.visitVarInsn(ALOAD, 0);
        lm.visitVarInsn(ALOAD, 4); // ex is 4
        lm.visitTypeInsn(CHECKCAST, "java/lang/Throwable");
        lm.visitFieldInsn(PUTFIELD, classInternalName, "exception", "Ljava/lang/Throwable;");

        // this.state = catchState;
        lm.visitVarInsn(ALOAD, 0);
        lm.visitVarInsn(ILOAD, 2); // catchState is 2
        lm.visitFieldInsn(PUTFIELD, classInternalName, "state", "I");

        // this.hasPendingReturn = false
        if (hasFinallyBlocks) {
            lm.visitVarInsn(ALOAD, 0);
            lm.visitLdcInsn(false);
            lm.visitFieldInsn(PUTFIELD, classInternalName, HAS_PENDING_RETURN_FIELD_NAME, Type.getDescriptor(boolean.class));
        }

        // this.hasPendingJump = false
        if (hasPendingJump) {
            lm.visitVarInsn(ALOAD, 0);
            lm.visitLdcInsn(false);
            lm.visitFieldInsn(PUTFIELD, classInternalName, HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));
        }

        // return this.next(null);
        lm.visitVarInsn(ALOAD, 0);
        lm.visitInsn(ACONST_NULL);
        lm.visitMethodInsn(INVOKEVIRTUAL, classInternalName, "next", "(Ljava/lang/Object;)Ljava/util/concurrent/CompletableFuture;", false);
        lm.visitInsn(ARETURN);

        // success:
        lm.visitLabel(success);

        // this.state = resumeState;
        lm.visitVarInsn(ALOAD, 0);
        lm.visitVarInsn(ILOAD, 1); // resumeState is 1
        lm.visitFieldInsn(PUTFIELD, classInternalName, "state", "I");

        // return this.next(val);
        lm.visitVarInsn(ALOAD, 0);
        lm.visitVarInsn(ALOAD, 3); // val is 3
        lm.visitMethodInsn(INVOKEVIRTUAL, classInternalName, "next", "(Ljava/lang/Object;)Ljava/util/concurrent/CompletableFuture;", false);
        lm.visitInsn(ARETURN);

        if (parameters.shouldEmitVariableNames()) {
            Label methodEnd = new Label();
            lm.visitLabel(methodEnd);
            lm.visitLocalVariable(
                    "resumeState",
                    Type.getDescriptor(int.class),
                    null,
                    methodStart2,
                    methodEnd,
                    1);
            lm.visitLocalVariable(
                    "catchState",
                    Type.getDescriptor(int.class),
                    null,
                    methodStart2,
                    methodEnd,
                    2);
            lm.visitLocalVariable(
                    "result",
                    Type.getDescriptor(Object.class),
                    null,
                    methodStart2,
                    methodEnd,
                    3);
            lm.visitLocalVariable(
                    "ex",
                    Type.getDescriptor(Object.class),
                    null,
                    methodStart2,
                    methodEnd,
                    4);
        }

        lm.visitMaxs(0, 0);
        lm.visitEnd();
    }

    private void compilePushState(ClassWriter classWriter, String classInternalName, int maxPending) {
        MethodVisitor visitor = classWriter.visitMethod(
                ACC_SYNTHETIC,
                PUSH_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.VOID_TYPE, Type.INT_TYPE, Type.INT_TYPE),
                null,
                null);
        visitor.visitCode();

        Label methodStart = null;
        if (parameters.shouldEmitVariableNames()) {
            visitor.visitLabel(methodStart = new Label());
        }

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                classInternalName,
                FRAMES_COUNT_FIELD_NAME,
                Type.getDescriptor(int.class));

        Label defaultLabel = new Label();
        int[] keys = new int[maxPending];
        Label[] labels = new Label[maxPending];
        for (int i = 0; i < maxPending; i++) {
            keys[i] = i;
            labels[i] = new Label();
        }

        visitor.visitLookupSwitchInsn(defaultLabel, keys, labels);
        for (int i = 0; i < maxPending; i++) {
            visitor.visitLabel(labels[i]);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitVarInsn(ILOAD, 1);
            visitor.visitFieldInsn(
                    PUTFIELD,
                    classInternalName,
                    FRAME_TYPE_FIELD_NAME + i,
                    Type.getDescriptor(int.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitVarInsn(ILOAD, 2);
            visitor.visitFieldInsn(
                    PUTFIELD,
                    classInternalName,
                    FRAME_STATE_FIELD_NAME + i,
                    Type.getDescriptor(int.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(i + 1);
            visitor.visitFieldInsn(
                    PUTFIELD,
                    classInternalName,
                    FRAMES_COUNT_FIELD_NAME,
                    Type.getDescriptor(int.class));

            visitor.visitInsn(RETURN);
        }

        visitor.visitLabel(defaultLabel);
        visitor.visitTypeInsn(NEW, Type.getInternalName(AsyncStateMachineException.class));
        visitor.visitInsn(DUP);
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(AsyncStateMachineException.class),
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);
        visitor.visitInsn(ATHROW);

        if (parameters.shouldEmitVariableNames()) {
            Label methodEnd = new Label();
            visitor.visitLabel(methodEnd);
            visitor.visitLocalVariable(
                    "type",
                    Type.getDescriptor(int.class),
                    null,
                    methodStart,
                    methodEnd,
                    1);
            visitor.visitLocalVariable(
                    "state",
                    Type.getDescriptor(int.class),
                    null,
                    methodStart,
                    methodEnd,
                    2);
        }

        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compileHasFinallyFrame(ClassWriter classWriter, String classInternalName, int maxFrames, boolean hasPendingJump) {
        MethodVisitor visitor = classWriter.visitMethod(
                ACC_SYNTHETIC,
                HAS_FINALLY_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.BOOLEAN_TYPE),
                null,
                null);
        visitor.visitCode();

        if (hasPendingJump) {
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, classInternalName, HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));

            Label noPendingJumpLabel = new Label();
            visitor.visitJumpInsn(IFEQ, noPendingJumpLabel);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, classInternalName, JUMP_STATE_FIELD_NAME, Type.getDescriptor(int.class));
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitInsn(SWAP);
            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    classInternalName,
                    HAS_FINALLY_FRAME_BEFORE_STATE_METHOD_NAME,
                    Type.getMethodDescriptor(Type.BOOLEAN_TYPE, Type.INT_TYPE),
                    false);
            visitor.visitInsn(IRETURN);

            visitor.visitLabel(noPendingJumpLabel);
        }

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                classInternalName,
                FRAMES_COUNT_FIELD_NAME,
                Type.getDescriptor(int.class));

        Label defaultLabel = new Label();
        int[] keys = new int[maxFrames + 1];
        Label[] labels = new Label[maxFrames + 1];
        for (int i = 0; i <= maxFrames; i++) {
            keys[i] = i;
            labels[i] = new Label();
        }
        visitor.visitLookupSwitchInsn(defaultLabel, keys, labels);

        for (int i = 0; i <= maxFrames; i++) {
            visitor.visitLabel(labels[i]);

            for (int j = i - 1; j >= 0; j--) {
                visitor.visitVarInsn(ALOAD, 0);
                visitor.visitFieldInsn(
                        GETFIELD,
                        classInternalName,
                        FRAME_TYPE_FIELD_NAME + j,
                        Type.getDescriptor(int.class));

                visitor.visitLdcInsn(GeneratorStackEntryType.FINALLY.getInternalIndex());

                Label postCondition = new Label();
                visitor.visitJumpInsn(IF_ICMPNE, postCondition);
                visitor.visitLdcInsn(true);
                visitor.visitInsn(IRETURN);
                visitor.visitLabel(postCondition);
            }

            visitor.visitLdcInsn(false);
            visitor.visitInsn(IRETURN);
        }

        visitor.visitLabel(defaultLabel);
        visitor.visitTypeInsn(NEW, Type.getInternalName(AsyncStateMachineException.class));
        visitor.visitInsn(DUP);
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(AsyncStateMachineException.class),
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);
        visitor.visitInsn(ATHROW);

        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compileHasFinallyFrameBeforeState(ClassWriter classWriter, String classInternalName, int maxFrames) {
        MethodVisitor visitor = classWriter.visitMethod(
                ACC_SYNTHETIC,
                HAS_FINALLY_FRAME_BEFORE_STATE_METHOD_NAME,
                Type.getMethodDescriptor(Type.BOOLEAN_TYPE, Type.INT_TYPE),
                null,
                null);
        visitor.visitCode();

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                classInternalName,
                FRAMES_COUNT_FIELD_NAME,
                Type.getDescriptor(int.class));

        Label defaultLabel = new Label();
        int[] keys = new int[maxFrames + 1];
        Label[] labels = new Label[maxFrames + 1];
        for (int i = 0; i <= maxFrames; i++) {
            keys[i] = i;
            labels[i] = new Label();
        }
        visitor.visitLookupSwitchInsn(defaultLabel, keys, labels);

        for (int i = 0; i <= maxFrames; i++) {
            visitor.visitLabel(labels[i]);

            for (int j = i - 1; j >= 0; j--) {
                visitor.visitVarInsn(ALOAD, 0);
                visitor.visitFieldInsn(
                        GETFIELD,
                        classInternalName,
                        FRAME_STATE_FIELD_NAME + j,
                        Type.getDescriptor(int.class));
                visitor.visitVarInsn(ILOAD, 1);

                Label isValidState = new Label();
                visitor.visitJumpInsn(IF_ICMPNE, isValidState);
                visitor.visitLdcInsn(false);
                visitor.visitInsn(IRETURN);
                visitor.visitLabel(isValidState);

                visitor.visitVarInsn(ALOAD, 0);
                visitor.visitFieldInsn(
                        GETFIELD,
                        classInternalName,
                        FRAME_TYPE_FIELD_NAME + j,
                        Type.getDescriptor(int.class));

                visitor.visitLdcInsn(GeneratorStackEntryType.FINALLY.getInternalIndex());

                Label postCondition = new Label();
                visitor.visitJumpInsn(IF_ICMPNE, postCondition);
                visitor.visitLdcInsn(true);
                visitor.visitInsn(IRETURN);
                visitor.visitLabel(postCondition);
            }

            visitor.visitLdcInsn(false);
            visitor.visitInsn(IRETURN);
        }

        visitor.visitLabel(defaultLabel);
        visitor.visitTypeInsn(NEW, Type.getInternalName(AsyncStateMachineException.class));
        visitor.visitInsn(DUP);
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(AsyncStateMachineException.class),
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);
        visitor.visitInsn(ATHROW);

        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compilePopPendingFinallyState(ClassWriter classWriter, String classInternalName, int maxInternalFrames) {
        MethodVisitor visitor = classWriter.visitMethod(
                ACC_SYNTHETIC,
                POP_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.INT_TYPE),
                null,
                null);
        visitor.visitCode();

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                classInternalName,
                FRAMES_COUNT_FIELD_NAME,
                Type.getDescriptor(int.class));

        Label defaultLabel = new Label();
        int[] keys = new int[maxInternalFrames];
        Label[] labels = new Label[maxInternalFrames];
        for (int i = 0; i < maxInternalFrames; i++) {
            keys[i] = i + 1;
            labels[i] = new Label();
        }

        visitor.visitLookupSwitchInsn(defaultLabel, keys, labels);

        for (int i = 0; i < maxInternalFrames; i++) {
            visitor.visitLabel(labels[i]);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(i);
            visitor.visitFieldInsn(
                    PUTFIELD,
                    classInternalName,
                    FRAMES_COUNT_FIELD_NAME,
                    Type.getDescriptor(int.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(
                    GETFIELD,
                    classInternalName,
                    FRAME_STATE_FIELD_NAME + i,
                    Type.getDescriptor(int.class));

            visitor.visitInsn(IRETURN);
        }

        visitor.visitLabel(defaultLabel);
        visitor.visitTypeInsn(NEW, Type.getInternalName(AsyncStateMachineException.class));
        visitor.visitInsn(DUP);
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(AsyncStateMachineException.class),
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);
        visitor.visitInsn(ATHROW);

        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compilePeekPendingFinallyState(ClassWriter classWriter, String classInternalName, int maxInternalFrames) {
        MethodVisitor visitor = classWriter.visitMethod(
                ACC_SYNTHETIC,
                PEEK_FINALLY_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.INT_TYPE),
                null,
                null);
        visitor.visitCode();

        Label begin = new Label();
        visitor.visitLabel(begin);

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                classInternalName,
                FRAMES_COUNT_FIELD_NAME,
                Type.getDescriptor(int.class));

        Label defaultLabel = new Label();
        int[] keys = new int[maxInternalFrames];
        Label[] labels = new Label[maxInternalFrames];
        for (int i = 0; i < maxInternalFrames; i++) {
            keys[i] = i + 1;
            labels[i] = new Label();
        }

        visitor.visitLookupSwitchInsn(defaultLabel, keys, labels);

        for (int i = 0; i < maxInternalFrames; i++) {
            visitor.visitLabel(labels[i]);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, classInternalName, FRAME_TYPE_FIELD_NAME + i, Type.getDescriptor(int.class));
            visitor.visitLdcInsn(GeneratorStackEntryType.FINALLY.getInternalIndex());

            Label label = new Label();
            visitor.visitJumpInsn(IF_ICMPEQ, label);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(i);
            visitor.visitFieldInsn(PUTFIELD, classInternalName, FRAMES_COUNT_FIELD_NAME, Type.getDescriptor(int.class));
            visitor.visitJumpInsn(GOTO, begin);

            visitor.visitLabel(label);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(
                    GETFIELD,
                    classInternalName,
                    FRAME_STATE_FIELD_NAME + i,
                    Type.getDescriptor(int.class));

            visitor.visitInsn(IRETURN);
        }

        visitor.visitLabel(defaultLabel);
        visitor.visitTypeInsn(NEW, Type.getInternalName(AsyncStateMachineException.class));
        visitor.visitInsn(DUP);
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(AsyncStateMachineException.class),
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE),
                false);
        visitor.visitInsn(ATHROW);

        visitor.visitMaxs(0, 0);
        visitor.visitEnd();
    }

    private void compileGeneratorAwaitTransition(MethodVisitor visitor, CompilerContext context, BoundGeneratorAwaitTransitionNode node) {
        visitor.visitVarInsn(ALOAD, 0);
        compileExpression(visitor, context, node.expression);
        visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.resumeState));
        visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.catchState));

        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                context.getAsyncContext().getClassName(),
                AWAIT_TRANSITION_METHOD_NAME,
                "(Ljava/util/concurrent/CompletableFuture;II)Ljava/util/concurrent/CompletableFuture;",
                false);

        visitor.visitInsn(ARETURN);
    }

    private void compileGoToGeneratorState(MethodVisitor visitor, CompilerContext context, BoundSetGeneratorStateNode node) {
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.boundary));
        visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), "state", Type.getDescriptor(int.class));
    }

    private void compileGeneratorReturn(MethodVisitor visitor, CompilerContext context, BoundGeneratorReturnNode node) {
        if (node.pendingState != null) {
            visitor.visitVarInsn(ALOAD, 0);
            if (node.expression == null) {
                visitor.visitInsn(ACONST_NULL);
            } else {
                compileExpression(visitor, context, node.expression);
                if (node.expression.type instanceof SValueType valueType) {
                    valueType.compileBoxing(visitor);
                }
            }
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), "result", Type.getDescriptor(Object.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(true);
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_RETURN_FIELD_NAME, Type.getDescriptor(boolean.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitInsn(ACONST_NULL);
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), "exception", Type.getDescriptor(Throwable.class));

            if (context.getAsyncContext().hasPendingJump()) {
                visitor.visitVarInsn(ALOAD, 0);
                visitor.visitLdcInsn(false);
                visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));
            }

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.pendingState));
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), "state", Type.getDescriptor(int.class));

            compileGeneratorContinue(visitor, context);
        } else {
            compileGeneratorInvalidState(visitor, context);

            if (node.expression == null) {
                visitor.visitInsn(ACONST_NULL);
            } else {
                compileExpression(visitor, context, node.expression);
                if (node.expression.type instanceof SValueType valueType) {
                    valueType.compileBoxing(visitor);
                }
            }

            visitor.visitMethodInsn(
                    INVOKESTATIC,
                    Type.getInternalName(CompletableFuture.class),
                    "completedFuture",
                    Type.getMethodDescriptor(Type.getType(CompletableFuture.class), Type.getType(Object.class)),
                    false);
            visitor.visitInsn(ARETURN);
        }
    }

    private void compileGeneratorContinue(MethodVisitor visitor, CompilerContext context) {
        visitor.visitJumpInsn(GOTO, context.getAsyncContext().getContinueLabel());
    }

    private void compileGeneratorJump(MethodVisitor visitor, CompilerContext context, BoundGeneratorJumpNode node) {
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitLdcInsn(true);
        visitor.visitFieldInsn(
                PUTFIELD,
                context.getAsyncContext().getClassName(),
                HAS_PENDING_JUMP_FIELD_NAME,
                Type.getDescriptor(boolean.class));

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.state));
        visitor.visitFieldInsn(
                PUTFIELD,
                context.getAsyncContext().getClassName(),
                JUMP_STATE_FIELD_NAME,
                Type.getDescriptor(int.class));

        if (node.finallyEpilogue != null) {
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.finallyEpilogue));
            visitor.visitFieldInsn(
                    PUTFIELD,
                    context.getAsyncContext().getClassName(),
                    "state",
                    Type.getDescriptor(int.class));
        } else {
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    context.getAsyncContext().getClassName(),
                    PEEK_FINALLY_FRAME_METHOD_NAME,
                    Type.getMethodDescriptor(Type.INT_TYPE),
                    false);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitInsn(SWAP);
            visitor.visitFieldInsn(
                    PUTFIELD,
                    context.getAsyncContext().getClassName(),
                    "state",
                    Type.getDescriptor(int.class));
        }
    }

    private void compileGeneratorRethrow(MethodVisitor visitor, CompilerContext context) {
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                context.getAsyncContext().getClassName(),
                "exception",
                Type.getDescriptor(Throwable.class));
        visitor.visitInsn(ATHROW);
    }

    private void compileGeneratorForgetException(MethodVisitor visitor, CompilerContext context) {
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitInsn(ACONST_NULL);
        visitor.visitFieldInsn(
                PUTFIELD,
                context.getAsyncContext().getClassName(),
                "exception",
                Type.getDescriptor(Throwable.class));
    }

    private void compileGeneratorFinallyExit(MethodVisitor visitor, CompilerContext context, BoundGeneratorFinallyExitNode node) {
        /*
            if (this.exception != null) {
                this.state = catchState;
                break;
            }
        */
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                context.getAsyncContext().getClassName(),
                "exception",
                Type.getDescriptor(Throwable.class));

        Label end = new Label();
        visitor.visitJumpInsn(IFNULL, end);
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.catchState));
        visitor.visitFieldInsn(
                PUTFIELD,
                context.getAsyncContext().getClassName(),
                "state",
                Type.getDescriptor(int.class));
        compileGeneratorContinue(visitor, context);
        visitor.visitLabel(end);

        /*
            if (this.hasPendingReturn) {
                return CompletableFuture.completedFuture(this.result);
            }
        */

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(GETFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_RETURN_FIELD_NAME, Type.getDescriptor(boolean.class));

        Label end2 = new Label();
        visitor.visitJumpInsn(IFEQ, end2);

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                context.getAsyncContext().getClassName(),
                "result",
                Type.getDescriptor(Object.class));
        visitor.visitMethodInsn(
                INVOKESTATIC,
                Type.getInternalName(CompletableFuture.class),
                "completedFuture",
                Type.getMethodDescriptor(Type.getType(CompletableFuture.class), Type.getType(Object.class)),
                false);
        visitor.visitInsn(ARETURN);
        visitor.visitLabel(end2);

        if (context.getAsyncContext().hasPendingJump()) {
            // if (this.hasPendingJump) { ... }

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));

            Label end3 = new Label();
            visitor.visitJumpInsn(IFEQ, end3);

            // TODO: too simple
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, context.getAsyncContext().getClassName(), JUMP_STATE_FIELD_NAME, Type.getDescriptor(int.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitInsn(SWAP);
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), "state", Type.getDescriptor(int.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(false);
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));

            visitor.visitLabel(end3);
        }
    }

    private void compileGeneratorPushState(MethodVisitor visitor, CompilerContext context, BoundGeneratorPushStateNode node) {
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitLdcInsn(node.type.getInternalIndex());
        visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.state));
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                context.getAsyncContext().getClassName(),
                PUSH_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.VOID_TYPE, Type.INT_TYPE, Type.INT_TYPE),
                false);
    }

    private void compileGeneratorPopPendingFinally(MethodVisitor visitor, CompilerContext context, BoundGeneratorPopPendingFinallyStateNode node) {
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                context.getAsyncContext().getClassName(),
                POP_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.INT_TYPE),
                false);
        visitor.visitInsn(POP);
    }

    private void compileGeneratorFinallyEpilogue(MethodVisitor visitor, CompilerContext context, BoundGeneratorFinallyEpilogueNode node) {
        // this.popFrame();
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                context.getAsyncContext().getClassName(),
                POP_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.INT_TYPE),
                false);
        visitor.visitInsn(POP);

        if (node.exceptionState != null) {
            // Exceptions thrown from a finally block leave that finally first,
            // then continue through the enclosing catch/finally chain.
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(
                    GETFIELD,
                    context.getAsyncContext().getClassName(),
                    "exception",
                    Type.getDescriptor(Throwable.class));

            Label end = new Label();
            visitor.visitJumpInsn(IFNULL, end);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.exceptionState));
            visitor.visitFieldInsn(
                    PUTFIELD,
                    context.getAsyncContext().getClassName(),
                    "state",
                    Type.getDescriptor(int.class));
            compileGeneratorContinue(visitor, context);

            visitor.visitLabel(end);
        }

        // if (this.hasFinallyFrame()) { this.state = this.peekFinallyFrame(); break; }
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                context.getAsyncContext().getClassName(),
                HAS_FINALLY_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.BOOLEAN_TYPE),
                false);

        {
            Label end = new Label();

            visitor.visitJumpInsn(IFEQ, end);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    context.getAsyncContext().getClassName(),
                    PEEK_FINALLY_FRAME_METHOD_NAME,
                    Type.getMethodDescriptor(Type.INT_TYPE),
                    false);
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitInsn(SWAP);
            visitor.visitFieldInsn(
                    PUTFIELD,
                    context.getAsyncContext().getClassName(),
                    "state",
                    Type.getDescriptor(int.class));
            compileGeneratorContinue(visitor, context);

            visitor.visitLabel(end);
        }

        // if (this.exception != null) { this.state = -1; break; }
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitFieldInsn(
                GETFIELD,
                context.getAsyncContext().getClassName(),
                "exception",
                Type.getDescriptor(Throwable.class));

        {
            Label end = new Label();

            visitor.visitJumpInsn(IFNULL, end);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(-1);
            visitor.visitFieldInsn(
                    PUTFIELD,
                    context.getAsyncContext().getClassName(),
                    "state",
                    Type.getDescriptor(int.class));
            compileGeneratorContinue(visitor, context);

            visitor.visitLabel(end);
        }

        // if (this.hasPendingReturn) { return CompletableFuture.completedFuture(this.result); }
        {
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_RETURN_FIELD_NAME, Type.getDescriptor(boolean.class));

            Label end2 = new Label();
            visitor.visitJumpInsn(IFEQ, end2);

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(
                    GETFIELD,
                    context.getAsyncContext().getClassName(),
                    "result",
                    Type.getDescriptor(Object.class));
            visitor.visitMethodInsn(
                    INVOKESTATIC,
                    Type.getInternalName(CompletableFuture.class),
                    "completedFuture",
                    Type.getMethodDescriptor(Type.getType(CompletableFuture.class), Type.getType(Object.class)),
                    false);
            visitor.visitInsn(ARETURN);

            visitor.visitLabel(end2);
        }

        if (context.getAsyncContext().hasPendingJump()) {
            // if (this.hasPendingJump) { ... }

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));

            Label end3 = new Label();
            visitor.visitJumpInsn(IFEQ, end3);

            // TODO: too simple
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, context.getAsyncContext().getClassName(), JUMP_STATE_FIELD_NAME, Type.getDescriptor(int.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitInsn(SWAP);
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), "state", Type.getDescriptor(int.class));

            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitLdcInsn(false);
            visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), HAS_PENDING_JUMP_FIELD_NAME, Type.getDescriptor(boolean.class));

            compileGeneratorContinue(visitor, context);

            visitor.visitLabel(end3);
        }

        // this.state = nextState; break;
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitLdcInsn(context.getAsyncContext().getStateIndex(node.nextState));
        visitor.visitFieldInsn(
                PUTFIELD,
                context.getAsyncContext().getClassName(),
                "state",
                Type.getDescriptor(int.class));
        compileGeneratorContinue(visitor, context);
    }

    private void compileGeneratorFinallyDispatch(MethodVisitor visitor, CompilerContext context) {
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                context.getAsyncContext().getClassName(),
                HAS_FINALLY_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.BOOLEAN_TYPE),
                false);

        Label end = new Label();
        visitor.visitJumpInsn(IFEQ, end);

        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                context.getAsyncContext().getClassName(),
                POP_FRAME_METHOD_NAME,
                Type.getMethodDescriptor(Type.INT_TYPE),
                false);
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitInsn(SWAP);
        visitor.visitFieldInsn(
                PUTFIELD,
                context.getAsyncContext().getClassName(),
                "state",
                Type.getDescriptor(int.class));
        compileGeneratorContinue(visitor, context);

        visitor.visitLabel(end);
    }

    private void compileGeneratorInvalidState(MethodVisitor visitor, CompilerContext context) {
        // set state to invalid to prevent consequent calls to next()
        visitor.visitVarInsn(ALOAD, 0);
        visitor.visitLdcInsn(-2);
        visitor.visitFieldInsn(PUTFIELD, context.getAsyncContext().getClassName(), "state", Type.getDescriptor(int.class));
    }

    private void compileExpression(MethodVisitor visitor, CompilerContext context, BoundExpressionNode expression) {
        emitLineNumber(visitor, context, expression);
        switch (expression.getNodeType()) {
            case NULL_EXPRESSION -> compileNull(visitor);
            case BOOLEAN_LITERAL -> compileBooleanLiteral(visitor, (BoundBooleanLiteralExpressionNode) expression);
            case INTEGER_LITERAL -> compileIntegerLiteral(visitor, (BoundIntegerLiteralExpressionNode) expression);
            case INTEGER64_LITERAL -> compileInteger64Literal(visitor, (BoundInteger64LiteralExpressionNode) expression);
            case FLOAT_LITERAL -> compileFloatLiteral(visitor, (BoundFloatLiteralExpressionNode) expression);
            case STRING_LITERAL -> compileStringLiteral(visitor, (BoundStringLiteralExpressionNode) expression);
            case CHAR_LITERAL -> compileCharLiteral(visitor, (BoundCharLiteralExpressionNode) expression);
            case PARENTHESIZED_EXPRESSION -> compileExpression(visitor, context, ((BoundParenthesizedExpressionNode) expression).inner);
            case UNARY_EXPRESSION -> compileUnaryExpression(visitor, context, (BoundUnaryExpressionNode) expression);
            case BINARY_EXPRESSION -> compileBinaryExpression(visitor, context, (BoundBinaryExpressionNode) expression);
            case IN_EXPRESSION -> compileInExpression(visitor, context, (BoundInExpressionNode) expression);
            case IS_EXPRESSION -> compileIsExpression(visitor, context, (BoundIsExpressionNode) expression);
            case TYPE_CAST_EXPRESSION -> compileTypeCastExpression(visitor, context, (BoundTypeCastExpressionNode) expression);
            case CONDITIONAL_EXPRESSION -> compileConditionalExpression(visitor, context, (BoundConditionalExpressionNode) expression);
            case IMPLICIT_CAST -> compileImplicitCastExpression(visitor, context, (BoundImplicitCastExpressionNode) expression);
            case CONVERSION -> compileConversionExpression(visitor, context, (BoundConversionNode) expression);
            case NAME_EXPRESSION -> compileNameExpression(visitor, context, (BoundNameExpressionNode) expression);
            case THIS_EXPRESSION -> compileThisExpression(visitor, context, (BoundThisExpressionNode) expression);
            case STATIC_REFERENCE -> compileStaticReferenceExpression();
            case REF_ARGUMENT_EXPRESSION -> compileRefArgumentExpression(visitor, context, (BoundRefArgumentExpressionNode) expression);
            case METHOD_INVOCATION_EXPRESSION -> compileMethodInvocationExpression(visitor, context, (BoundMethodInvocationExpressionNode) expression);
            case BASE_METHOD_INVOCATION_EXPRESSION -> compileBaseMethodInvocationExpression(visitor, context, (BoundBaseMethodInvocationExpressionNode) expression);
            case PROPERTY_ACCESS_EXPRESSION -> compilePropertyAccessExpression(visitor, context, (BoundPropertyAccessExpressionNode) expression);
            case ARRAY_CREATION_EXPRESSION -> compileArrayCreationExpression(visitor, context, (BoundArrayCreationExpressionNode) expression);
            case ARRAY_INITIALIZER_EXPRESSION -> compileArrayInitializerExpression(visitor, context, (BoundArrayInitializerExpressionNode) expression);
            case OBJECT_CREATION_EXPRESSION -> compileObjectCreationExpression(visitor, context, (BoundObjectCreationExpressionNode) expression);
            case COLLECTION_EXPRESSION -> compileCollectionExpression(visitor, context, (BoundCollectionExpressionNode) expression);
            case INDEX_EXPRESSION -> compileIndexExpression(visitor, context, (BoundIndexExpressionNode) expression);
            case LAMBDA_EXPRESSION -> compileLambdaExpression(visitor, context, (BoundLambdaExpressionNode) expression);
            case FUNCTION_INVOCATION -> compileFunctionInvocationExpression(visitor, context, (BoundFunctionInvocationExpression) expression);
            case OBJECT_INVOCATION -> compileVariableInvocation(visitor, context, (BoundObjectInvocationExpression) expression);
            case GENERATOR_GET_VALUE -> compileGeneratorGetValue(visitor, context, (BoundGeneratorGetValueNode) expression);
            case STACK_LOAD -> compileStackLoad(visitor, (BoundStackLoadNode) expression);
            case FUNCTION_AS_LAMBDA -> compileFunctionAsLambda(visitor, context, (BoundFunctionAsLambdaExpressionNode) expression);
            case META_CAST_EXPRESSION -> compileMetaCastExpression(visitor, context, (BoundMetaCastExpressionNode) expression);
            case META_TYPE_EXPRESSION -> compileMetaTypeExpression(visitor, (BoundMetaTypeExpressionNode) expression);
            case META_TYPE_OF_EXPRESSION -> compileMetaTypeOfExpression(visitor, context, (BoundMetaTypeOfExpressionNode) expression);
            case THROW_EXPRESSION -> compileThrowExpression(visitor, context, (BoundThrowExpressionNode) expression);
            default -> throw new InternalException();
        }
    }

    private void compileNull(MethodVisitor visitor) {
        visitor.visitInsn(ACONST_NULL);
    }

    private void compileBooleanLiteral(MethodVisitor visitor, BoundBooleanLiteralExpressionNode literal) {
        visitor.visitInsn(literal.value ? ICONST_1 : ICONST_0);
    }

    private void compileIntegerLiteral(MethodVisitor visitor, BoundIntegerLiteralExpressionNode literal) {
        visitor.visitLdcInsn(literal.value);
    }

    private void compileInteger64Literal(MethodVisitor visitor, BoundInteger64LiteralExpressionNode literal) {
        visitor.visitLdcInsn(literal.value);
    }

    private void compileFloatLiteral(MethodVisitor visitor, BoundFloatLiteralExpressionNode literal) {
        visitor.visitLdcInsn(literal.value);
    }

    private void compileStringLiteral(MethodVisitor visitor, BoundStringLiteralExpressionNode literal) {
        visitor.visitLdcInsn(literal.value);
    }

    private void compileCharLiteral(MethodVisitor visitor, BoundCharLiteralExpressionNode literal) {
        visitor.visitLdcInsn(literal.value);
    }

    private void compileUnaryExpression(MethodVisitor visitor, CompilerContext context, BoundUnaryExpressionNode expression) {
        compileExpression(visitor, context, expression.operand);
        expression.operator.operation.apply(visitor, context);
    }

    private void compileBinaryExpression(MethodVisitor visitor, CompilerContext context, BoundBinaryExpressionNode expression) {
        if (expression.operator.operation instanceof StringConcatOperation) {
            compileStringConcatExpression(visitor, context, expression);
            return;
        }

        BufferedMethodVisitor buffer = new BufferedMethodVisitor();
        compileExpression(visitor, context, expression.left);
        compileExpression(buffer, context, expression.right);
        expression.operator.operation.apply(visitor, buffer, context, expression.left.type, expression.right.type);
    }

    private void compileStringConcatExpression(MethodVisitor visitor, CompilerContext context, BoundBinaryExpressionNode expression) {
        List<StringConcatPart> parts = new ArrayList<>();
        collectStringConcatParts(expression, parts);

        int index = 0;
        boolean hasPreviousResult = false;
        while (index < parts.size()) {
            List<SType> types = new ArrayList<>();
            if (hasPreviousResult) {
                types.add(SString.instance);
            }

            int capacity = StringConcatOperation.MAX_INDY_CONCAT_ARG_SLOTS - types.size();
            int end = Math.min(index + capacity, parts.size());
            while (index < end) {
                StringConcatPart part = parts.get(index++);
                compileExpression(visitor, context, part.expression);
                types.add(part.compileConversion(visitor, context));
            }

            StringConcatOperation.compileInvokeDynamic(visitor, types);
            hasPreviousResult = true;
        }
    }

    private void collectStringConcatParts(BoundExpressionNode expression, List<StringConcatPart> parts) {
        BoundExpressionNode unwrapped = expression;
        while (unwrapped instanceof BoundParenthesizedExpressionNode parenthesized) {
            unwrapped = parenthesized.inner;
        }

        if (unwrapped instanceof BoundBinaryExpressionNode binary &&
                binary.operator.operation instanceof StringConcatOperation operation) {
            collectStringConcatParts(binary.left, operation, true, parts);
            collectStringConcatParts(binary.right, operation, false, parts);
        } else {
            throw new InternalException();
        }
    }

    private void collectStringConcatParts(
            BoundExpressionNode expression,
            StringConcatOperation operation,
            boolean left,
            List<StringConcatPart> parts
    ) {
        BoundExpressionNode unwrapped = expression;
        while (unwrapped instanceof BoundParenthesizedExpressionNode parenthesized) {
            unwrapped = parenthesized.inner;
        }

        if (unwrapped instanceof BoundBinaryExpressionNode binary &&
                binary.operator.operation instanceof StringConcatOperation) {
            collectStringConcatParts(binary, parts);
        } else {
            parts.add(new StringConcatPart(expression, operation, left));
        }
    }

    private record StringConcatPart(BoundExpressionNode expression, StringConcatOperation operation, boolean left) {

        public SType compileConversion(MethodVisitor visitor, CompilerContext context) {
            if (left) {
                return operation.compileLeftConversion(visitor, context, expression.type);
            } else {
                return operation.compileRightConversion(visitor, context, expression.type);
            }
        }
    }

    private void compileInExpression(MethodVisitor visitor, CompilerContext context, BoundInExpressionNode expression) {
        expression.method.compileInvoke(visitor, context, () -> {
            compileExpression(visitor, context, expression.right);
            compileExpression(visitor, context, expression.left);
        });
    }

    private void compileIsExpression(MethodVisitor visitor, CompilerContext context, BoundIsExpressionNode is) {
        compileExpression(visitor, context, is.expression);

        // lower "not" pattern
        boolean not = false;
        BoundPatternNode current = is.pattern;
        while (current instanceof BoundNotPattern notPattern) {
            not = !not;
            current = notPattern.inner;
        }

        // at this stage 'current' cannot be BoundNotPattern
        switch (current.getNodeType()) {
            case CONSTANT_PATTERN -> compileConstantPatternCheck(visitor, is, not, (BoundConstantPatternNode) current);
            case TYPE_PATTERN -> compileTypePatternCheck(visitor, is, not, (BoundTypePatternNode) current);
            case DECLARATION_PATTERN -> compileDeclarationPatternCheck(visitor, context, is, not, (BoundDeclarationPatternNode) current);
            default -> throw new InternalException();
        }
    }

    private void compileConstantPatternCheck(MethodVisitor visitor, BoundIsExpressionNode is, boolean not, BoundConstantPatternNode pattern) {
        switch (pattern.expression.getNodeType()) {
            case NULL_EXPRESSION -> {
                if (is.expression.type instanceof SValueType valueType) {
                    valueType.compileBoxing(visitor);
                }
                Label elseLabel = new Label();
                Label endLabel = new Label();
                visitor.visitJumpInsn(not ? IFNONNULL : IFNULL, elseLabel);
                visitor.visitInsn(ICONST_0);
                visitor.visitJumpInsn(GOTO, endLabel);
                visitor.visitLabel(elseLabel);
                visitor.visitInsn(ICONST_1);
                visitor.visitLabel(endLabel);
            }
            case BOOLEAN_LITERAL -> {
                BoundBooleanLiteralExpressionNode literal = (BoundBooleanLiteralExpressionNode) pattern.expression;
                if (is.expression.type == SBoolean.instance) {
                    loadBoolConstantAndCompare(visitor, not != literal.value);
                } else {
                    if (is.expression.type instanceof SValueType valueType) {
                        valueType.compileBoxing(visitor);
                    }
                    Label canCastLabel = new Label();
                    Label endLabel = new Label();
                    // ..., expr
                    visitor.visitInsn(DUP);
                    // ..., expr, expr
                    visitor.visitTypeInsn(INSTANCEOF, Type.getInternalName(Boolean.class));
                    // ..., expr, bool
                    visitor.visitJumpInsn(IFNE, canCastLabel);
                    // ..., expr
                    visitor.visitInsn(POP);
                    // ...
                    visitor.visitInsn(not ? ICONST_1 : ICONST_0);
                    // ..., false
                    visitor.visitJumpInsn(GOTO, endLabel);

                    visitor.visitLabel(canCastLabel);
                    // ..., expr
                    visitor.visitTypeInsn(CHECKCAST, Type.getInternalName(Boolean.class));
                    // ..., (Boolean)(expr)
                    SBoolean.instance.compileUnboxing(visitor);
                    loadBoolConstantAndCompare(visitor, not != literal.value);

                    visitor.visitLabel(endLabel);
                }
            }
            case INTEGER_LITERAL -> {
                BoundIntegerLiteralExpressionNode literal = (BoundIntegerLiteralExpressionNode) pattern.expression;
                if (is.expression.type == SInt.instance) {
                    loadInt32ConstantAndCompare(visitor, not, literal.value);
                } else {
                    if (is.expression.type instanceof SValueType valueType) {
                        valueType.compileBoxing(visitor);
                    }
                    Label canCastLabel = new Label();
                    Label endLabel = new Label();
                    // ..., expr
                    visitor.visitInsn(DUP);
                    // ..., expr, expr
                    visitor.visitTypeInsn(INSTANCEOF, Type.getInternalName(Integer.class));
                    // ..., expr, bool
                    visitor.visitJumpInsn(IFNE, canCastLabel);
                    // ..., expr
                    visitor.visitInsn(POP);
                    // ...
                    visitor.visitInsn(not ? ICONST_1 : ICONST_0);
                    // ..., false
                    visitor.visitJumpInsn(GOTO, endLabel);

                    visitor.visitLabel(canCastLabel);
                    // ..., expr
                    visitor.visitTypeInsn(CHECKCAST, Type.getInternalName(Integer.class));
                    // ..., (Boolean)(expr)
                    SInt.instance.compileUnboxing(visitor);
                    loadInt32ConstantAndCompare(visitor, not, literal.value);

                    visitor.visitLabel(endLabel);
                }
            }
            case INTEGER64_LITERAL -> {
                BoundInteger64LiteralExpressionNode literal = (BoundInteger64LiteralExpressionNode) pattern.expression;
                if (is.expression.type == SInt.instance) {
                    loadInt64ConstantAndCompare(visitor, not, literal.value);
                } else {
                    if (is.expression.type instanceof SValueType valueType) {
                        valueType.compileBoxing(visitor);
                    }
                    Label canCastLabel = new Label();
                    Label endLabel = new Label();
                    // ..., expr
                    visitor.visitInsn(DUP);
                    // ..., expr, expr
                    visitor.visitTypeInsn(INSTANCEOF, Type.getInternalName(Long.class));
                    // ..., expr, bool
                    visitor.visitJumpInsn(IFNE, canCastLabel);
                    // ..., expr
                    visitor.visitInsn(POP);
                    // ...
                    visitor.visitInsn(not ? ICONST_1 : ICONST_0);
                    // ..., false
                    visitor.visitJumpInsn(GOTO, endLabel);

                    visitor.visitLabel(canCastLabel);
                    // ..., expr
                    visitor.visitTypeInsn(CHECKCAST, Type.getInternalName(Long.class));
                    // ..., (Boolean)(expr)
                    SInt64.instance.compileUnboxing(visitor);
                    loadInt64ConstantAndCompare(visitor, not, literal.value);

                    visitor.visitLabel(endLabel);
                }
            }
            case FLOAT_LITERAL -> {
                BoundFloatLiteralExpressionNode literal = (BoundFloatLiteralExpressionNode) pattern.expression;
                if (is.expression.type == SInt.instance) {
                    loadFloat64ConstantAndCompare(visitor, not, literal.value);
                } else {
                    if (is.expression.type instanceof SValueType valueType) {
                        valueType.compileBoxing(visitor);
                    }
                    Label canCastLabel = new Label();
                    Label endLabel = new Label();
                    // ..., expr
                    visitor.visitInsn(DUP);
                    // ..., expr, expr
                    visitor.visitTypeInsn(INSTANCEOF, Type.getInternalName(Double.class));
                    // ..., expr, bool
                    visitor.visitJumpInsn(IFNE, canCastLabel);
                    // ..., expr
                    visitor.visitInsn(POP);
                    // ...
                    visitor.visitInsn(not ? ICONST_1 : ICONST_0);
                    // ..., false
                    visitor.visitJumpInsn(GOTO, endLabel);

                    visitor.visitLabel(canCastLabel);
                    // ..., expr
                    visitor.visitTypeInsn(CHECKCAST, Type.getInternalName(Double.class));
                    // ..., (Boolean)(expr)
                    SFloat.instance.compileUnboxing(visitor);
                    loadFloat64ConstantAndCompare(visitor, not, literal.value);

                    visitor.visitLabel(endLabel);
                }
            }
            default -> throw new InternalException();
        }
    }

    private void loadBoolConstantAndCompare(MethodVisitor visitor, boolean value) {
        visitor.visitInsn(value ? ICONST_1 : ICONST_0);
        Label elseLabel = new Label();
        Label endLabel = new Label();
        visitor.visitJumpInsn(IF_ICMPEQ, elseLabel);
        visitor.visitInsn(ICONST_0);
        visitor.visitJumpInsn(GOTO, endLabel);
        visitor.visitLabel(elseLabel);
        visitor.visitInsn(ICONST_1);
        visitor.visitLabel(endLabel);
    }

    private void loadInt32ConstantAndCompare(MethodVisitor visitor, boolean negate, int value) {
        visitor.visitLdcInsn(value);
        Label elseLabel = new Label();
        Label endLabel = new Label();
        visitor.visitJumpInsn(negate ? IF_ICMPNE : IF_ICMPEQ, elseLabel);
        visitor.visitInsn(ICONST_0);
        visitor.visitJumpInsn(GOTO, endLabel);
        visitor.visitLabel(elseLabel);
        visitor.visitInsn(ICONST_1);
        visitor.visitLabel(endLabel);
    }

    private void loadInt64ConstantAndCompare(MethodVisitor visitor, boolean negate, long value) {
        visitor.visitLdcInsn(value);
        Label elseLabel = new Label();
        Label endLabel = new Label();
        visitor.visitInsn(LCMP);
        visitor.visitJumpInsn(negate ? IFNE : IFEQ, elseLabel);
        visitor.visitInsn(ICONST_0);
        visitor.visitJumpInsn(GOTO, endLabel);
        visitor.visitLabel(elseLabel);
        visitor.visitInsn(ICONST_1);
        visitor.visitLabel(endLabel);
    }
    private void loadFloat64ConstantAndCompare(MethodVisitor visitor, boolean negate, double value) {
        visitor.visitLdcInsn(value);
        Label elseLabel = new Label();
        Label endLabel = new Label();
        visitor.visitInsn(DCMPL); // TODO: NaN?
        visitor.visitJumpInsn(negate ? IFNE : IFEQ, elseLabel);
        visitor.visitInsn(ICONST_0);
        visitor.visitJumpInsn(GOTO, endLabel);
        visitor.visitLabel(elseLabel);
        visitor.visitInsn(ICONST_1);
        visitor.visitLabel(endLabel);
    }

    private void compileTypePatternCheck(MethodVisitor visitor, BoundIsExpressionNode is, boolean not, BoundTypePatternNode pattern) {
        if (is.expression.type instanceof SValueType valueType) {
            valueType.compileBoxing(visitor);
        }

        if (pattern.typeNode.type instanceof SValueType valueType) {
            visitor.visitTypeInsn(INSTANCEOF, valueType.getBoxed().getInternalName());
        } else {
            visitor.visitTypeInsn(INSTANCEOF, pattern.typeNode.type.getInternalName());
        }

        if (not) {
            visitor.visitInsn(ICONST_1);
            visitor.visitInsn(IXOR);
        }
    }

    private void compileDeclarationPatternCheck(MethodVisitor visitor, CompilerContext context, BoundIsExpressionNode is, boolean not, BoundDeclarationPatternNode pattern) {
        if (is.expression.type instanceof SValueType valueType) {
            valueType.compileBoxing(visitor);
        }

        // ..., <expr>
        visitor.visitInsn(DUP);
        // ..., <expr>, <expr>

        String castToType;
        if (pattern.typeNode.type instanceof SValueType valueType) {
            castToType = valueType.getBoxed().getInternalName();
        } else {
            castToType = pattern.typeNode.type.getInternalName();
        }

        visitor.visitTypeInsn(INSTANCEOF, castToType);
        // ..., <expr>, <instanceof>
        visitor.visitInsn(DUP);
        // ..., <expr>, <instanceof>, <instanceof>

        Label elseLabel = new Label();
        Label endLabel = new Label();
        visitor.visitJumpInsn(IFEQ, elseLabel);
        // ..., <expr>, <instanceof>
        visitor.visitInsn(SWAP);
        // ..., <instanceof>, <expr>
        visitor.visitTypeInsn(CHECKCAST, castToType);
        // ..., <instanceof>, <casted>
        if (pattern.typeNode.type instanceof SValueType valueType) {
            valueType.compileUnboxing(visitor);
        }
        pattern.symbolNode.symbolRef.asVariable().compileStore(context, visitor);
        // ..., <instanceof>
        visitor.visitJumpInsn(GOTO, endLabel);

        visitor.visitLabel(elseLabel);
        // ..., <expr>, <instanceof>
        visitor.visitInsn(SWAP);
        // ..., <instanceof>, <expr>
        visitor.visitInsn(POP);
        // ..., <instanceof>
        visitor.visitLabel(endLabel);

        if (not) {
            visitor.visitInsn(ICONST_1);
            visitor.visitInsn(IXOR);
        }
    }

    private void compileTypeCastExpression(MethodVisitor visitor, CompilerContext context, BoundTypeCastExpressionNode test) {
        compileExpression(visitor, context, test.expression);
        if (test.expression.type instanceof SValueType valueType) {
            valueType.compileBoxing(visitor);
        }

        String referenceTypeInternalName;
        if (test.type.type instanceof SValueType valueType) {
            referenceTypeInternalName = valueType.getBoxed().getInternalName();
        } else {
            referenceTypeInternalName = test.type.type.getInternalName();
        }

        Label canCastLabel = new Label();
        Label endLabel = new Label();

        // ..., expr
        visitor.visitInsn(DUP); // expression on the stack is always 1 stack size, because if it's not we box possible long/double value
        // ..., expr, expr
        visitor.visitTypeInsn(INSTANCEOF, referenceTypeInternalName);
        // ..., expr, bool
        visitor.visitJumpInsn(IFNE, canCastLabel);
        // ..., expr
        visitor.visitInsn(POP);
        // ...
        if (test.type.type.isReference()) {
            visitor.visitInsn(ACONST_NULL);
        } else {
            test.type.type.storeDefaultValue(visitor);
        }
        // ..., NULL/default
        visitor.visitJumpInsn(GOTO, endLabel);

        visitor.visitLabel(canCastLabel);
        // ..., expr
        visitor.visitTypeInsn(CHECKCAST, referenceTypeInternalName);
        // ..., casted_expr
        if (test.type.type instanceof SValueType valueType) {
            valueType.compileUnboxing(visitor);
        }

        visitor.visitLabel(endLabel);
    }

    private void compileConditionalExpression(MethodVisitor visitor, CompilerContext context, BoundConditionalExpressionNode expression) {
        compileExpression(visitor, context, expression.condition);

        Label elseLabel = new Label();
        visitor.visitJumpInsn(IFEQ, elseLabel);
        compileExpression(visitor, context, expression.whenTrue);
        Label endLabel = new Label();
        visitor.visitJumpInsn(GOTO, endLabel);
        visitor.visitLabel(elseLabel);
        compileExpression(visitor, context, expression.whenFalse);
        visitor.visitLabel(endLabel);
    }

    private void compileImplicitCastExpression(MethodVisitor visitor, CompilerContext context, BoundImplicitCastExpressionNode expression) {
        compileExpression(visitor, context, expression.operand);
        expression.operation.apply(visitor);
    }

    private void compileConversionExpression(MethodVisitor visitor, CompilerContext context, BoundConversionNode expression) {
        switch (expression.conversionInfo.type()) {
            case IDENTITY -> compileExpression(visitor, context, expression.expression);

            case IMPLICIT_CAST -> compileImplicitCastConversion(visitor, context, expression);

            case FUNCTION_TO_INTERFACE -> compileFunctionToInterfaceConversion(
                    visitor,
                    context,
                    Objects.requireNonNull(expression.conversionInfo.function()),
                    getFunctionalInterface(expression.type));

            case FUNCTION_TO_GENERIC -> compileFunctionToGeneric(
                    visitor,
                    context,
                    Objects.requireNonNull(expression.conversionInfo.function()),
                    (SGenericFunction) expression.type);

            case METHOD_GROUP_TO_INTERFACE -> compileInstanceMethodToInterface(
                    visitor,
                    context,
                    (BoundMethodGroupExpressionNode) expression.expression,
                    Objects.requireNonNull(expression.conversionInfo.method()),
                    getFunctionalInterface(expression.type));

            case METHOD_GROUP_TO_GENERIC -> compileMethodToGeneric(
                    visitor,
                    context,
                    (BoundMethodGroupExpressionNode) expression.expression,
                    Objects.requireNonNull(expression.conversionInfo.method()),
                    (SGenericFunction) expression.type);

            default -> throw new InternalException();
        }
    }

    private void compileImplicitCastConversion(MethodVisitor visitor, CompilerContext context, BoundConversionNode expression) {
        compileExpression(visitor, context, expression.expression);
        expression.conversionInfo.cast().apply(visitor);
    }

    private SFunctionalInterface getFunctionalInterface(SType type) {
        if (type instanceof SFunctionalInterface functionalInterface) {
            return functionalInterface;
        }

        SFunction callableType = type.getCallableType();
        if (callableType instanceof SFunctionalInterface functionalInterface) {
            return functionalInterface;
        }

        throw new InternalException();
    }

    private void compileFunctionToInterfaceConversion(MethodVisitor visitor, CompilerContext context, Function function, SFunctionalInterface functionalInterface) {
        Handle impl = new Handle(
                H_INVOKESTATIC,
                context.getClassName(),
                function.getInternalName(),
                function.getFunctionType().getMethodDescriptor(),
                false);

        compileInterfaceReference(visitor, functionalInterface, impl);
    }

    private void compileFunctionToGeneric(MethodVisitor visitor, CompilerContext context, Function function, SGenericFunction genericFunction) {
        Handle bsm = new Handle(
                H_INVOKESTATIC,
                Type.getInternalName(LambdaMetafactory.class),
                "metafactory",
                "(Ljava/lang/invoke/MethodHandles$Lookup;"
                        + "Ljava/lang/String;"
                        + "Ljava/lang/invoke/MethodType;"
                        + "Ljava/lang/invoke/MethodType;"
                        + "Ljava/lang/invoke/MethodHandle;"
                        + "Ljava/lang/invoke/MethodType;)"
                        + "Ljava/lang/invoke/CallSite;",
                false);

        Handle impl = new Handle(
                H_INVOKESTATIC,
                context.getClassName(),
                function.getInternalName(),
                function.getFunctionType().getMethodDescriptor(),
                false);

        visitor.visitInvokeDynamicInsn(
                genericFunction.getMethodName(),
                Type.getMethodDescriptor(Type.getObjectType(genericFunction.getInternalName())),
                bsm,
                Type.getType(genericFunction.getMethodDescriptor()),
                impl,
                Type.getType(genericFunction.getMethodDescriptor()));
    }

    private void compileInstanceMethodToInterface(MethodVisitor visitor, CompilerContext context, BoundMethodGroupExpressionNode methodGroupNode, MethodReference method, SFunctionalInterface functionalInterface) {
        Type[] captures = method.isStatic() ? new Type[0] : new Type[] { methodGroupNode.callee.type.getAsmType() };
        if (!method.isStatic()) {
            compileExpression(visitor, context, methodGroupNode.callee);
        }
        Handle impl = getMethodReferenceHandle(context, methodGroupNode, method, captures);
        compileInterfaceReference(visitor, functionalInterface, impl, captures);
    }

    private void compileInterfaceReference(MethodVisitor visitor, SFunctionalInterface target, Handle impl, Type... captures) {
        // A reference must implement the same inherited descriptors as a lambda.
        var methods = InterfaceHelper.getFuncInterfaceMethods(target.getJavaClass());
        Handle bootstrap = new Handle(
                H_INVOKESTATIC,
                Type.getInternalName(LambdaMetafactory.class),
                "altMetafactory",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;" +
                        "[Ljava/lang/Object;)Ljava/lang/invoke/CallSite;",
                false);
        List<Object> arguments = new ArrayList<>();
        arguments.add(Type.getType(target.getRawMethodDescriptor()));
        arguments.add(impl);
        arguments.add(Type.getType(target.getIntermediateMethodDescriptor()));
        arguments.add(LambdaMetafactory.FLAG_BRIDGES);
        arguments.add(methods.size() - 1);
        for (int i = 1; i < methods.size(); i++) {
            arguments.add(Type.getType(methods.get(i)));
        }
        visitor.visitInvokeDynamicInsn(target.getMethodName(), Type.getMethodDescriptor(target.getAsmType(), captures),
                bootstrap, arguments.toArray());
    }

    private void compileMethodToGeneric(
            MethodVisitor visitor,
            CompilerContext context,
            BoundMethodGroupExpressionNode methodGroupNode,
            MethodReference method,
            SGenericFunction genericFunction
    ) {
        Handle bsm = new Handle(
                H_INVOKESTATIC,
                Type.getInternalName(LambdaMetafactory.class),
                "metafactory",
                "(Ljava/lang/invoke/MethodHandles$Lookup;"
                        + "Ljava/lang/String;"
                        + "Ljava/lang/invoke/MethodType;"
                        + "Ljava/lang/invoke/MethodType;"
                        + "Ljava/lang/invoke/MethodHandle;"
                        + "Ljava/lang/invoke/MethodType;)"
                        + "Ljava/lang/invoke/CallSite;",
                false);

        Type[] captures;
        if (method.isStatic()) {
            captures = new Type[0];
        } else {
            compileExpression(visitor, context, methodGroupNode.callee);
            captures = new Type[] { Type.getType(methodGroupNode.callee.type.getDescriptor()) };
        }
        Handle impl = getMethodReferenceHandle(context, methodGroupNode, method, captures);
        visitor.visitInvokeDynamicInsn(
                genericFunction.getMethodName(),
                Type.getMethodDescriptor(genericFunction.getAsmType(), captures),
                bsm,
                Type.getType(genericFunction.getMethodDescriptor()),
                impl,
                Type.getType(genericFunction.getMethodDescriptor()));
    }

    private Handle getMethodReferenceHandle(
            CompilerContext context,
            BoundMethodGroupExpressionNode group,
            MethodReference method,
            Type[] captures
    ) {
        // An erased Object result must be cast before adapting it to the
        // callback. LambdaMetafactory alone can unbox a Long as an int.
        if (method instanceof NativeMethodReference nativeMethod && method.getVisibility() == Visibility.PUBLIC &&
                method.getReturn().getDescriptor().equals(nativeMethod.getUnderlying().getReturnType().descriptorString())) {
            Method target = nativeMethod.getUnderlying();
            boolean isInterface = target.getDeclaringClass().isInterface();
            int tag = method.isStatic() ? H_INVOKESTATIC : isInterface ? H_INVOKEINTERFACE : H_INVOKEVIRTUAL;
            return new Handle(
                    tag,
                    Type.getInternalName(target.getDeclaringClass()),
                    target.getName(),
                    Type.getMethodDescriptor(target),
                    isInterface);
        }

        // Built-ins, extensions and private accesses can emit more than a single JVM call.
        // Use their normal invocation code in a static adapter for LambdaMetafactory.
        SDeclaredType owner = context.getMemberAccessClassType();
        String ownerName = owner != null ? owner.getInternalName() : context.getClassName();
        String name = "$methodRef$" + context.getNextUniqueIndex();
        List<SType> parameters = method.getParameterTypes();
        Type[] args = Arrays.copyOf(captures, captures.length + parameters.size());
        for (int i = 0; i < parameters.size(); i++) {
            args[captures.length + i] = Type.getType(parameters.get(i).getDescriptor());
        }
        Type result = Type.getType(method.getReturn().getDescriptor());
        String descriptor = Type.getMethodDescriptor(result, args);
        MethodVisitor adapter = context.getClassWriter().visitMethod(
                ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, name, descriptor, null, null);
        adapter.visitCode();
        BoundCallTarget target = new BoundCallTarget(method, BoundCallTarget.DispatchKind.NORMAL, group.access);
        compileMethodCallTarget(adapter, context, target, () -> {
            int index = 0;
            for (Type arg : args) {
                adapter.visitVarInsn(arg.getOpcode(ILOAD), index);
                index += arg.getSize();
            }
        });
        adapter.visitInsn(result.getOpcode(IRETURN));
        adapter.visitMaxs(0, 0);
        adapter.visitEnd();
        return new Handle(H_INVOKESTATIC, ownerName, name, descriptor, false);
    }

    private void compileStaticReferenceExpression() {

    }

    private void compileNameExpression(MethodVisitor visitor, CompilerContext context, BoundNameExpressionNode expression) {
        if (expression.getSymbol() instanceof Variable variable) {
            variable.compileLoad(context, visitor);
        } else {
            throw new InternalException("Not implemented.");
        }
    }

    private void compileThisExpression(MethodVisitor visitor, CompilerContext context, BoundThisExpressionNode expression) {
        compileThisReference(visitor, context, expression.type);
    }

    private void compileThisReference(MethodVisitor visitor, CompilerContext context, SType type) {
        String fieldName = context.getAsyncThisFieldName();
        if (fieldName == null) {
            if (context.isExtension()) {
                visitor.visitVarInsn(type.getLoadInst(), 0);
            } else {
                visitor.visitVarInsn(ALOAD, 0);
            }
        } else {
            visitor.visitVarInsn(ALOAD, 0);
            visitor.visitFieldInsn(GETFIELD, context.getAsyncContext().getClassName(), fieldName, type.getDescriptor());
        }
    }

    private void compileRefArgumentExpression(MethodVisitor visitor, CompilerContext context, BoundRefArgumentExpressionNode expression) {
        Variable variable = expression.name.symbolRef.asVariable();
        LocalVariable holder = expression.holder;
        context.setStackIndex(holder);

        String refClassDescriptor = holder.getType().getInternalName();
        visitor.visitTypeInsn(NEW, refClassDescriptor);
        // ..., Ref
        visitor.visitInsn(DUP);
        // ..., Ref, Ref
        visitor.visitInsn(DUP);
        // ..., Ref, Ref, Ref
        variable.compileLoad(context, visitor);
        // ..., Ref, Ref, Ref, value
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                refClassDescriptor,
                "<init>",
                Type.getMethodDescriptor(Type.VOID_TYPE, Type.getType(variable.getType().getJavaClass())),
                false);
        // ..., Ref, Ref
        holder.compileStore(context, visitor);
        // ..., Ref
    }

    private void compileMethodInvocationExpression(MethodVisitor visitor, CompilerContext context, BoundMethodInvocationExpressionNode invocation) {
        compileMethodCallTarget(
                visitor,
                context,
                invocation.target,
                () -> {
                    compileExpression(visitor, context, invocation.objectReference);
                    for (BoundExpressionNode expression : invocation.arguments.arguments) {
                        compileExpression(visitor, context, expression);
                    }
                });

        releaseRefVariables(visitor, context, invocation.refVariables);
    }

    private void compileBaseMethodInvocationExpression(MethodVisitor visitor, CompilerContext context, BoundBaseMethodInvocationExpressionNode invocation) {
        compileMethodCallTarget(visitor, context, invocation.target, () -> {
            compileThisReference(visitor, context, context.getClassType());
            for (BoundExpressionNode expression : invocation.arguments.arguments) {
                compileExpression(visitor, context, expression);
            }
        });

        releaseRefVariables(visitor, context, invocation.refVariables);
    }

    private void compileMethodCallTarget(
            MethodVisitor visitor,
            CompilerContext context,
            BoundCallTarget target,
            Runnable compileArguments
    ) {
        if (target.dispatch() == BoundCallTarget.DispatchKind.BASE) {
            target.method().compileBaseInvoke(visitor, context, compileArguments);
        } else if (target.access() == BoundCallTarget.AccessStrategy.METHOD_HANDLE) {
            target.method().compileMethodHandleInvoke(visitor, context, compileArguments);
        } else {
            target.method().compileInvoke(visitor, context, compileArguments);
        }
    }

    private void compilePropertyAccessExpression(MethodVisitor visitor, CompilerContext context, BoundPropertyAccessExpressionNode propertyAccess) {
        if (!propertyAccess.property.property.canLoad()) {
            throw new InternalException();
        }

        compilePropertyLoad(
                visitor, context,
                propertyAccess.target,
                () -> compileExpression(visitor, context, propertyAccess.callee));
    }

    private void compilePropertyLoad(
            MethodVisitor visitor,
            CompilerContext context,
            BoundPropertyTarget target,
            Runnable compileCallee
    ) {
        if (target.access() == BoundPropertyTarget.AccessStrategy.VAR_HANDLE) {
            target.property().compileVarHandleLoad(visitor, context, compileCallee);
        } else {
            target.property().compileLoad(visitor, context, compileCallee);
        }
    }

    private void compilePropertyStore(
            MethodVisitor visitor,
            CompilerContext context,
            BoundPropertyTarget target,
            Runnable compileCallee,
            Runnable compileValue
    ) {
        if (target.access() == BoundPropertyTarget.AccessStrategy.VAR_HANDLE) {
            target.property().compileVarHandleStore(visitor, context, compileCallee, compileValue);
        } else {
            target.property().compileStore(visitor, context, compileCallee, compileValue);
        }
    }

    private void compilePropertyLoadModifyStore(
            MethodVisitor visitor,
            CompilerContext context,
            BoundPropertyTarget target,
            Runnable compileCallee,
            Runnable compileModify
    ) {
        if (target.access() == BoundPropertyTarget.AccessStrategy.VAR_HANDLE) {
            target.property().compileVarHandleLoadModifyStore(visitor, context, compileCallee, compileModify);
        } else {
            target.property().compileLoadModifyStore(visitor, context, compileCallee, compileModify);
        }
    }

    private void compileArrayCreationExpression(MethodVisitor visitor, CompilerContext context, BoundArrayCreationExpressionNode expression) {
        compileExpression(visitor, context, expression.lengthExpression);

        SArrayType arrayType = (SArrayType) expression.type;
        SType elementsType = arrayType.getElementsType();
        if (elementsType instanceof SValueType valueType) {
            visitor.visitIntInsn(NEWARRAY, valueType.getArrayTypeInst());
        } else {
            visitor.visitTypeInsn(ANEWARRAY, elementsType.getInternalName());
        }
    }

    private void compileArrayInitializerExpression(MethodVisitor visitor, CompilerContext context, BoundArrayInitializerExpressionNode expression) {
        visitor.visitLdcInsn(expression.items.size());

        SArrayType arrayType = (SArrayType) expression.type;
        SType elementsType = arrayType.getElementsType();
        if (elementsType instanceof SValueType valueType) {
            visitor.visitIntInsn(NEWARRAY, valueType.getArrayTypeInst());
        } else {
            visitor.visitTypeInsn(ANEWARRAY, elementsType.getInternalName());
        }

        for (int i = 0; i < expression.items.size(); i++) {
            visitor.visitInsn(DUP);
            visitor.visitLdcInsn(i);
            compileExpression(visitor, context, expression.items.get(i));
            visitor.visitInsn(elementsType.getArrayStoreInst());
        }
    }

    private void compileObjectCreationExpression(MethodVisitor visitor, CompilerContext context, BoundObjectCreationExpressionNode creation) {
        visitor.visitTypeInsn(NEW, creation.typeNode.type.getInternalName());
        visitor.visitInsn(DUP);
        for (BoundExpressionNode expression : creation.arguments.arguments) {
            compileExpression(visitor, context, expression);
        }
        creation.constructor.compileInvoke(visitor);
    }

    private void compileCollectionExpression(MethodVisitor visitor, CompilerContext context, BoundCollectionExpressionNode expression) {
        visitor.visitLdcInsn(expression.list.size());

        SArrayType arrayType = (SArrayType) expression.type;
        SType elementsType = arrayType.getElementsType();
        if (elementsType instanceof SValueType valueType) {
            visitor.visitIntInsn(NEWARRAY, valueType.getArrayTypeInst());
        } else {
            visitor.visitTypeInsn(ANEWARRAY, elementsType.getInternalName());
        }

        for (int i = 0; i < expression.list.size(); i++) {
            visitor.visitInsn(DUP);
            visitor.visitLdcInsn(i);
            compileExpression(visitor, context, expression.list.get(i));
            visitor.visitInsn(elementsType.getArrayStoreInst());
        }
    }

    private void compileIndexExpression(MethodVisitor visitor, CompilerContext context, BoundIndexExpressionNode expression) {
        compileExpression(visitor, context, expression.callee);
        compileExpression(visitor, context, expression.index);
        expression.operation.compileGet(visitor);
    }

    private static String getSyntheticMethodPrefix(String sourceMethodName) {
        return switch (sourceMethodName) {
            case "<init>" -> "constructor";
            case "<clinit>" -> "staticInitializer";
            default -> sourceMethodName;
        };
    }

    private void compileLambdaExpression(MethodVisitor visitor, CompilerContext context, BoundLambdaExpressionNode expression) {
        String methodName;
        SType rawReturnType;
        SType actualReturnType;
        SType[] rawParameters;
        SType[] actualParameters;
        String rawMethodDescriptor;

        SFunction functionType = (SFunction) expression.type;
        if (functionType instanceof SFunctionalInterface functionalInterface) {
            methodName = functionalInterface.getMethodName();
            rawReturnType = functionalInterface.getRawReturnType();
            actualReturnType = functionalInterface.getActualReturnType();
            rawParameters = functionalInterface.getRawParameters();
            actualParameters = functionalInterface.getActualParameters();
            rawMethodDescriptor = functionalInterface.getRawMethodDescriptor();

        } else if (functionType instanceof SGenericFunction genericFunction) {
            methodName = genericFunction.getMethodName();
            rawReturnType = actualReturnType = genericFunction.getReturnType();
            rawParameters = actualParameters = genericFunction.getParameterTypes().toArray(new SType[0]);
            rawMethodDescriptor = genericFunction.getMethodDescriptor();
        } else {
            throw new InternalException();
        }

        int[] paramStackIndexes = StackHelper.buildStackIndexes(rawParameters);

        int lambdaIndex = context.getNextUniqueIndex();
        String name = "com/zergatul/scripting/dynamic/DynamicLambdaClass_" + lambdaIndex;
        ClassWriter writer = context.createClassWriter(
                CLASS_FILE_VERSION,
                ACC_PUBLIC,
                name,
                Type.getInternalName(Object.class),
                new String[] { functionType.getInternalName() });
        emitSourceFile(writer);

        List<Variable> closures = new ArrayList<>();
        for (CapturedVariable captured : expression.captured) {
            if (captured.getUnderlying() instanceof CapturedVariable inner) {
                // captured from another context
                context.addLocalVariable(inner.getClosure());
            }
            Variable closure = context.getVariableOfType(captured.getClosureClassName());
            if (closure == null) {
                throw new InternalException();
            }
            if (!closures.contains(closure)) {
                closures.add(closure);
            }
        }

        String constructorDescriptor = buildLambdaConstructor(name, writer, closures);

        SDeclaredType memberAccessClassType = context.getMemberAccessClassType();
        String ownerName = memberAccessClassType != null ?
                memberAccessClassType.getInternalName() :
                context.getClassName();
        ClassWriter ownerWriter = context.getClassWriter();

        Type[] bodyArgumentTypes = new Type[closures.size() + rawParameters.length];
        for (int i = 0; i < closures.size(); i++) {
            bodyArgumentTypes[i] = Type.getType(closures.get(i).getType().getDescriptor());
        }
        for (int i = 0; i < rawParameters.length; i++) {
            bodyArgumentTypes[closures.size() + i] = Type.getType(rawParameters[i].getDescriptor());
        }

        String sourceMethodName = context.getSourceMethodName();
        if (sourceMethodName == null) {
            throw new InternalException("Source method name is not set.");
        }
        String bodyMethodName = getSyntheticMethodPrefix(sourceMethodName) + "$lambda$" + lambdaIndex;
        String bodyMethodDescriptor = Type.getMethodDescriptor(
                Type.getType(rawReturnType.getDescriptor()),
                bodyArgumentTypes);

        MethodVisitor bodyVisitor = ownerWriter.visitMethod(
                ACC_STATIC | ACC_SYNTHETIC,
                bodyMethodName,
                bodyMethodDescriptor,
                null,
                null);
        bodyVisitor.visitCode();

        CompilerContext lambdaContext = context.createLambdaBodyMethod(
                actualReturnType,
                !actualReturnType.equals(rawReturnType));
        processContextStart(bodyVisitor, lambdaContext);

        LocalVariable[] closureParameters = new LocalVariable[closures.size()];
        for (int i = 0; i < closures.size(); i++) {
            closureParameters[i] = lambdaContext.addLocalParameter(null, closures.get(i).getType(), null);
            lambdaContext.setStackIndex(closureParameters[i]);
        }

        for (CapturedVariable captured : expression.captured) {
            Variable closure = context.getVariableOfType(captured.getClosureClassName());
            int index = closures.indexOf(closure);
            if (index < 0) {
                throw new InternalException();
            }

            captured.getClosure().set(closureParameters[index]);
        }

        LocalVariable[] rawArguments = new LocalVariable[rawParameters.length];
        for (int i = 0; i < rawParameters.length; i++) {
            rawArguments[i] = lambdaContext.addLocalParameter(null, rawParameters[i], null);
            lambdaContext.setStackIndex(rawArguments[i]);
        }

        for (int i = 0; i < expression.parameters.size(); i++) {
            BoundParameterNode parameter = expression.parameters.get(i);
            Variable variable = parameter.getName().symbolRef.asVariable();
            LocalVariable actualArgument;
            if (variable instanceof LocalVariable local) {
                actualArgument = local;
            } else if (variable instanceof LiftedVariable lifted) {
                actualArgument = lifted.getUnderlying();
            } else {
                throw new InternalException();
            }

            lambdaContext.addLocalVariable(parameter.getName().symbolRef);
            if (rawParameters[i].equals(actualParameters[i])) {
                actualArgument.setStackIndex(rawArguments[i].getStackIndex());
            } else {
                lambdaContext.setStackIndex(actualArgument);
                rawArguments[i].compileLoad(lambdaContext, bodyVisitor);
                if (parameter.getType() instanceof SValueType valueType) {
                    bodyVisitor.visitTypeInsn(CHECKCAST, valueType.getBoxed().getInternalName());
                    valueType.compileUnboxing(bodyVisitor);
                } else {
                    bodyVisitor.visitTypeInsn(CHECKCAST, parameter.getType().getInternalName());
                }
                actualArgument.compileStore(lambdaContext, bodyVisitor);
            }
        }

        if (!expression.lifted.isEmpty()) {
            compileClosureClass(bodyVisitor, lambdaContext, expression.lifted);
        }

        compileStatement(bodyVisitor, lambdaContext, expression.body);
        if (!functionType.isFunction()) {
            bodyVisitor.visitInsn(RETURN);
        }

        processContextEnd(bodyVisitor, lambdaContext);
        bodyVisitor.visitMaxs(0, 0);
        bodyVisitor.visitEnd();

        MethodVisitor invokeVisitor = writer.visitMethod(
                ACC_PUBLIC,
                methodName,
                rawMethodDescriptor,
                null,
                null);
        invokeVisitor.visitCode();

        for (int i = 0; i < closures.size(); i++) {
            invokeVisitor.visitVarInsn(ALOAD, 0);
            invokeVisitor.visitFieldInsn(
                    GETFIELD,
                    name,
                    "closure" + i,
                    closures.get(i).getType().getDescriptor());
        }
        for (int i = 0; i < rawParameters.length; i++) {
            invokeVisitor.visitVarInsn(rawParameters[i].getLoadInst(), paramStackIndexes[i]);
        }
        invokeVisitor.visitMethodInsn(
                INVOKESTATIC,
                ownerName,
                bodyMethodName,
                bodyMethodDescriptor,
                false);
        invokeVisitor.visitInsn(rawReturnType.getReturnInst());
        invokeVisitor.visitMaxs(0, 0);
        invokeVisitor.visitEnd();

        if (functionType instanceof SFunctionalInterface functionalInterface) {
            buildInterfaceBridges(writer, name, functionalInterface, rawMethodDescriptor);
        }

        writer.visitEnd();

        byte[] bytecode = writer.toByteArray();
        saveClassFile(name, bytecode);

        context.defineClass(name.replace('/', '.'), bytecode);

        visitor.visitTypeInsn(NEW, name);
        visitor.visitInsn(DUP);
        for (Variable closure : closures) {
            closure.compileLoad(context, visitor);
        }
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                name,
                "<init>",
                constructorDescriptor,
                false);
    }

    private void compileFunctionInvocationExpression(MethodVisitor visitor, CompilerContext context, BoundFunctionInvocationExpression expression) {
        for (BoundExpressionNode argument : expression.arguments.arguments) {
            compileExpression(visitor, context, argument);
        }

        Function symbol = expression.functionNode.function;
        SStaticFunction type = symbol.getFunctionType();
        visitor.visitMethodInsn(
                INVOKESTATIC,
                context.getClassName(),
                symbol.getInternalName(),
                type.getMethodDescriptor(),
                false);

        releaseRefVariables(visitor, context, expression.refVariables);
    }

    private void compileVariableInvocation(MethodVisitor visitor, CompilerContext context, BoundObjectInvocationExpression expression) {
        compileExpression(visitor, context, expression.callee);

        for (BoundExpressionNode argument : expression.arguments.arguments) {
            compileExpression(visitor, context, argument);
        }

        if (expression.callableType instanceof SGenericFunction genericFunction) {
            visitor.visitMethodInsn(
                    INVOKEINTERFACE,
                    genericFunction.getInternalName(),
                    genericFunction.getMethodName(),
                    genericFunction.getMethodDescriptor(),
                    true);
        } else if (expression.callableType instanceof SFunctionalInterface functionalInterface) {
            visitor.visitMethodInsn(
                    INVOKEINTERFACE,
                    functionalInterface.getInternalName(),
                    functionalInterface.getMethodName(),
                    functionalInterface.getRawMethodDescriptor(),
                    true);
            functionalInterface.compileReturnCast(visitor);
        } else {
            throw new InternalException();
        }
    }

    private void compileGeneratorGetValue(MethodVisitor visitor, CompilerContext context, BoundGeneratorGetValueNode node) {
        if (node.type == SVoidType.instance) {
            return;
        }

        SymbolRef parameter = context.getSymbol("@result");
        parameter.get().compileLoad(context, visitor);

        if (node.type instanceof SValueType valueType) {
            visitor.visitTypeInsn(CHECKCAST, valueType.getBoxed().getInternalName());
            valueType.compileUnboxing(visitor);
        } else {
            visitor.visitTypeInsn(CHECKCAST, node.type.getInternalName());
        }
    }

    private void compileStackLoad(MethodVisitor visitor, BoundStackLoadNode node) {
        visitor.visitVarInsn(node.type.getLoadInst(), node.index);
    }

    private void compileFunctionAsLambda(MethodVisitor visitor, CompilerContext context, BoundFunctionAsLambdaExpressionNode node) {
        Function function = (Function) node.name.getSymbolOrThrow();
        SStaticFunction type = function.getFunctionType();
        List<BoundParameterNode> parameters = new ArrayList<>(type.getParameters().size());
        List<LocalVariable> variables = new ArrayList<>(type.getParameters().size());
        CompilerContext lambdaContext = context.createInstanceMethod(type.getReturnType(), false, true);
        for (SType parameterType : type.getParameterTypes()) {
            SymbolRef symbolRef = lambdaContext.addLocalVariable("p" + variables.size(), parameterType, null);
            LocalVariable variable = symbolRef.asLocalVariable();
            lambdaContext.setStackIndex(variable);
            variables.add(variable);
            parameters.add(new BoundParameterNode(
                    new BoundNameExpressionNode(variable),
                    parameterType));
        }

        List<BoundExpressionNode> arguments = new ArrayList<>(type.getParameters().size());
        for (LocalVariable variable : variables) {
            arguments.add(new BoundNameExpressionNode(variable));
        }

        BoundFunctionInvocationExpression invocation = new BoundFunctionInvocationExpression(
                new BoundFunctionNode(node.name.syntaxNode, node.name.symbolRef.asFunction()),
                type.getReturnType(),
                new BoundArgumentsListNode(arguments));
        BoundStatementNode statement = type.getReturnType() == SVoidType.instance ?
                new BoundExpressionStatementNode(invocation) :
                new BoundReturnStatementNode(invocation);
        BoundLambdaExpressionNode lambda = new BoundLambdaExpressionNode(parameters, statement, node.type);
        compileLambdaExpression(visitor, context, lambda);
    }

    private void compileMetaCastExpression(MethodVisitor visitor, CompilerContext context, BoundMetaCastExpressionNode node) {
        compileExpression(visitor, context, node.expression);

        if (node.expression.type instanceof SValueType valueType) {
            valueType.compileBoxing(visitor);
        }

        if (node.type.type instanceof SValueType valueType) {
            visitor.visitTypeInsn(CHECKCAST, valueType.getBoxed().getInternalName());
        } else {
            visitor.visitTypeInsn(CHECKCAST, node.type.type.getInternalName());

        }

        if (node.type.type instanceof SValueType valueType) {
            valueType.compileUnboxing(visitor);
        }
    }

    private void compileMetaTypeExpression(MethodVisitor visitor, BoundMetaTypeExpressionNode node) {
        node.type.type.loadClassObject(visitor);
        visitor.visitMethodInsn(
                INVOKESTATIC,
                Type.getInternalName(RuntimeTypes.class),
                "get",
                Type.getMethodDescriptor(Type.getType(RuntimeType.class), Type.getType(Class.class)),
                false);
    }

    private void compileMetaTypeOfExpression(MethodVisitor visitor, CompilerContext context, BoundMetaTypeOfExpressionNode node) {
        if (node.expression.type.isReference()) {
            compileExpression(visitor, context, node.expression);
            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    Type.getInternalName(Object.class),
                    "getClass",
                    Type.getMethodDescriptor(Type.getType(Class.class)),
                    false);
        } else {
            node.expression.type.loadClassObject(visitor);
        }

        visitor.visitMethodInsn(
                INVOKESTATIC,
                Type.getInternalName(RuntimeTypes.class),
                "get",
                Type.getMethodDescriptor(Type.getType(RuntimeType.class), Type.getType(Class.class)),
                false);
    }

    private void compileThrowExpression(MethodVisitor visitor, CompilerContext context, BoundThrowExpressionNode node) {
        compileExpression(visitor, context, node.expression);
        visitor.visitInsn(ATHROW);
    }

    private void releaseRefVariables(MethodVisitor visitor, CompilerContext context, List<RefHolder> refs) {
        for (RefHolder ref : refs) {
            LocalVariable holder = ref.getHolder();
            Variable variable = ref.getVariable();
            holder.compileLoad(context, visitor);
            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    holder.getType().getInternalName(),
                    "get",
                    Type.getMethodDescriptor(Type.getType(variable.getType().getJavaClass())),
                    false);
            variable.compileStore(context, visitor);
        }
    }

    private void emitSourceFile(ClassWriter writer) {
        if (parameters.getSourceFile() != null) {
            writer.visitSource(parameters.getSourceFile(), null);
        }
    }

    private void emitLineNumber(MethodVisitor visitor, CompilerContext context, Locatable locatable) {
        if (parameters.shouldEmitLineNumbers()) {
            TextRange range = locatable.getRange();
            if (range == TextRange.MISSING) {
                return;
            }
            int line = range.getLine1();
            if (context.getLastEmittedLine() != line) {
                Label label = new Label();
                visitor.visitLabel(label);
                visitor.visitLineNumber(line, label);
                context.setLastEmittedLine(line);
            }
        }
    }

    private void saveClassFile(String name, byte[] bytecode) {
        if (parameters.isDebug()) {
            String[] parts = name.split("/");
            try {
                Files.write(Path.of(parts[parts.length - 1] + ".class"), bytecode);
            } catch (IOException e) {
                throw new RuntimeException("Cannot write class file.", e);
            }
        }
    }

    private CompilerContext createChildContext(MethodVisitor visitor, CompilerContext context) {
        context = context.createChild();
        processContextStart(visitor, context);
        return context;
    }

    private CompilerContext createChildContext(MethodVisitor visitor, CompilerContext context, Frame frame) {
        context = context.createChild(frame);
        processContextStart(visitor, context);
        return context;
    }

    private void processContextStart(MethodVisitor visitor, CompilerContext context) {
        if (parameters.shouldEmitVariableNames()) {
            Label label = new Label();
            context.setStartLabel(label);
            visitor.visitLabel(label);
        }
    }

    private void processContextEnd(MethodVisitor visitor, CompilerContext context) {
        processContextEnd(visitor, context, List.of());
    }

    private void processContextEnd(MethodVisitor visitor, CompilerContext context, List<LocalVariable> variables) {
        if (parameters.shouldEmitVariableNames()) {
            context.emitLocalVariableTable(visitor, variables);
        }
    }

    private void initVariableWithRawDefault(MethodVisitor visitor, LocalVariable variable) {
        if (variable.getType().isReference()) {
            visitor.visitInsn(ACONST_NULL);
        } else {
            variable.getType().storeDefaultValue(visitor);
        }
        visitor.visitVarInsn(variable.getType().getStoreInst(), variable.getStackIndex());
    }

    private void compileFinallyBlocks(MethodVisitor visitor, CompilerContext context, Frame stop) {
        Frame current = context.getFrame();
        while (true) {
            TryFinallyFrame tryFinally = current.getClosestTryFinally(stop);
            if (tryFinally == null) {
                break;
            }

            assert tryFinally.parent != null;
            compileBlockStatement(visitor, context.createChild(tryFinally.parent), tryFinally.finallyBlock);

            current = tryFinally.parent;
        }
    }

    private void compileMethodHandleCache(CompilerContext context) {
        if (context.getMethodHandleCache() == null) {
            return;
        }

        MethodHandleCache cache = context.getMethodHandleCache();

        ClassWriter writer = context.createClassWriter(
                CLASS_FILE_VERSION,
                ACC_PUBLIC,
                MethodHandleCache.INTERNAL_NAME,
                Type.getInternalName(Object.class),
                null);
        emitSourceFile(writer);

        // fields
        for (Map.Entry<Field, String> entry : cache.getFieldsMap().entrySet()) {
            String name = entry.getValue();
            FieldVisitor fieldVisitor = writer.visitField(
                    ACC_PUBLIC | ACC_STATIC | ACC_FINAL,
                    name,
                    Type.getDescriptor(VarHandle.class),
                    null, null);
            fieldVisitor.visitEnd();
        }

        // methods
        for (Map.Entry<Method, String> entry : cache.getMethodsMap().entrySet()) {
            String name = entry.getValue();
            FieldVisitor fieldVisitor = writer.visitField(
                    ACC_PUBLIC | ACC_STATIC | ACC_FINAL,
                    name,
                    Type.getDescriptor(MethodHandle.class),
                    null, null);
            fieldVisitor.visitEnd();
        }

        // static constructor
        MethodVisitor visitor = writer.visitMethod(ACC_STATIC, "<clinit>", Type.getMethodDescriptor(Type.VOID_TYPE), null, null);
        visitor.visitCode();

        // var caller = MethodHandles.lookup(); // stack index = 0
        visitor.visitMethodInsn(
                INVOKESTATIC,
                Type.getInternalName(MethodHandles.class),
                "lookup",
                Type.getMethodDescriptor(Type.getType(MethodHandles.Lookup.class)),
                false);
        visitor.visitVarInsn(ASTORE, 0);

        int stackTop = 1;
        Map<Class<?>, Integer> privateLookupStackIndexMap = new HashMap<>();

        for (Map.Entry<Field, String> entry : cache.getFieldsMap().entrySet()) {
            Field field = entry.getKey();
            String name = entry.getValue();
            Class<?> fieldDeclaringClass = field.getDeclaringClass();

            Integer existing = privateLookupStackIndexMap.get(fieldDeclaringClass);
            if (existing == null) {
                // var privateLookup = MethodHandles.privateLookupIn(fieldDeclaringClass, caller); // save to map
                visitor.visitLdcInsn(Type.getType(fieldDeclaringClass));
                visitor.visitVarInsn(ALOAD, 0);
                visitor.visitMethodInsn(
                        INVOKESTATIC,
                        Type.getInternalName(MethodHandles.class),
                        "privateLookupIn",
                        Type.getMethodDescriptor(Type.getType(MethodHandles.Lookup.class), Type.getType(Class.class), Type.getType(MethodHandles.Lookup.class)),
                        false);

                int stackIndex = stackTop++;
                visitor.visitVarInsn(ASTORE, stackIndex);
                privateLookupStackIndexMap.put(fieldDeclaringClass, stackIndex);
            }

            // load privateLookup for corresponding class
            visitor.visitVarInsn(ALOAD, privateLookupStackIndexMap.get(fieldDeclaringClass));

            // staticFieldVarHandle = privateLookup.findVarHandle/findStaticVarHandle(fieldDeclaringClass, fieldName, fieldType);
            visitor.visitLdcInsn(Type.getType(fieldDeclaringClass));
            visitor.visitLdcInsn(field.getName());
            SType.fromJavaType(field.getType()).loadClassObject(visitor);
            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    Type.getInternalName(MethodHandles.Lookup.class),
                    Modifier.isStatic(field.getModifiers()) ? "findStaticVarHandle" : "findVarHandle",
                    Type.getMethodDescriptor(
                            Type.getType(VarHandle.class),
                            Type.getType(Class.class),
                            Type.getType(String.class),
                            Type.getType(Class.class)),
                    false);

            visitor.visitFieldInsn(
                    PUTSTATIC,
                    MethodHandleCache.INTERNAL_NAME,
                    name,
                    Type.getDescriptor(VarHandle.class));
        }

        for (Map.Entry<Method, String> entry : cache.getMethodsMap().entrySet()) {
            Method method = entry.getKey();
            String name = entry.getValue();
            Class<?> methodDeclaringClass = method.getDeclaringClass();

            Integer existing = privateLookupStackIndexMap.get(methodDeclaringClass);
            if (existing == null) {
                // var privateLookup = MethodHandles.privateLookupIn(methodDeclaringClass, caller); // save to map
                visitor.visitLdcInsn(Type.getType(methodDeclaringClass));
                visitor.visitVarInsn(ALOAD, 0);
                visitor.visitMethodInsn(
                        INVOKESTATIC,
                        Type.getInternalName(MethodHandles.class),
                        "privateLookupIn",
                        Type.getMethodDescriptor(Type.getType(MethodHandles.Lookup.class), Type.getType(Class.class), Type.getType(MethodHandles.Lookup.class)),
                        false);

                int stackIndex = stackTop++;
                visitor.visitVarInsn(ASTORE, stackIndex);
                privateLookupStackIndexMap.put(methodDeclaringClass, stackIndex);
            }

            // load privateLookup for corresponding class
            visitor.visitVarInsn(ALOAD, privateLookupStackIndexMap.get(methodDeclaringClass));

            // staticFieldVarHandle = privateLookup.findStatic(methodDeclaringClass, methodName, methodType);
            visitor.visitLdcInsn(Type.getType(methodDeclaringClass));
            visitor.visitLdcInsn(method.getName());

            // MethodType.methodType(type1, new Class[] { type2, type3 })
            SType.fromJavaType(method.getReturnType()).loadClassObject(visitor);
            visitor.visitLdcInsn(method.getParameterCount());
            visitor.visitTypeInsn(ANEWARRAY, Type.getInternalName(Class.class));
            for (int i = 0; i < method.getParameterCount(); i++) {
                visitor.visitInsn(DUP);
                visitor.visitLdcInsn(i);
                SType.fromJavaType(method.getParameterTypes()[i]).loadClassObject(visitor);
                visitor.visitInsn(AASTORE);
            }

            visitor.visitMethodInsn(
                    INVOKESTATIC,
                    Type.getInternalName(MethodType.class),
                    "methodType",
                    Type.getMethodDescriptor(
                            Type.getType(MethodType.class),
                            Type.getType(Class.class),
                            Type.getType(Class.class.arrayType())),
                    false);

            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    Type.getInternalName(MethodHandles.Lookup.class),
                    Modifier.isStatic(method.getModifiers()) ? "findStatic" : "findVirtual",
                    Type.getMethodDescriptor(
                            Type.getType(MethodHandle.class),
                            Type.getType(Class.class),
                            Type.getType(String.class),
                            Type.getType(MethodType.class)),
                    false);

            visitor.visitFieldInsn(
                    PUTSTATIC,
                    MethodHandleCache.INTERNAL_NAME,
                    name,
                    Type.getDescriptor(MethodHandle.class));
        }

        visitor.visitInsn(RETURN);
        visitor.visitMaxs(0, 0);
        visitor.visitEnd();

        byte[] bytecode = writer.toByteArray();
        saveClassFile(MethodHandleCache.CLASS_NAME, bytecode);

        context.defineClass(MethodHandleCache.INTERNAL_NAME.replace('/', '.'), bytecode);
    }
}