package com.zergatul.scripting.type;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.parser.BinaryOperator;
import com.zergatul.scripting.parser.UnaryOperator;
import com.zergatul.scripting.type.operation.BinaryOperation;
import com.zergatul.scripting.type.operation.OverloadBinaryOperation;
import com.zergatul.scripting.type.operation.OverloadUnaryOperation;
import com.zergatul.scripting.type.operation.UnaryOperation;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Type;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public class SDeclaredType extends SReferenceType {

    private final String name;
    private final List<PropertyReference> properties = new ArrayList<>();
    private final List<ConstructorReference> constructors = new ArrayList<>();
    private final List<MethodReference> methods = new ArrayList<>();
    private final List<Bridge> bridges = new ArrayList<>();
    private final List<DeclaredUnaryOperationReference> unaryOperations = new ArrayList<>();
    private final List<DeclaredBinaryOperationReference> binaryOperations = new ArrayList<>();
    private final List<SType> interfaces = new ArrayList<>();
    private @Nullable SType baseType;
    private boolean hasDefaultConstructor;
    private @Nullable String internalName;
    private @Nullable Class<?> clazz;

    public SDeclaredType(String name) {
        this.name = name;
        this.hasDefaultConstructor = true;
        this.constructors.add(new DeclaredConstructorReference(this));
    }

    public void setInternalName(String internalName) {
        this.internalName = internalName;
    }

    public void setJavaClass(Class<?> clazz) {
        this.clazz = clazz;
    }

    public DeclaredFieldReference addField(SType type, String name, Visibility visibility) {
        DeclaredFieldReference property = new DeclaredFieldReference(this, type, name, visibility);
        properties.add(property);
        return property;
    }

    public DeclaredConstructorReference addConstructor(SMethodFunction function, Visibility visibility) {
        if (hasDefaultConstructor) {
            constructors.clear();
            hasDefaultConstructor = false;
        }

        DeclaredConstructorReference constructor = new DeclaredConstructorReference(this, function, visibility);
        constructors.add(constructor);
        return constructor;
    }

    public DeclaredMethodReference addMethod(MemberModifiers modifiers, SMethodFunction functionType, String name) {
        DeclaredMethodReference method = new DeclaredMethodReference(this, modifiers, name, functionType);
        methods.add(method);
        return method;
    }

    // Bridges participate in JVM dispatch only. Script lookup sees the typed method.
    public record Bridge(Method contract, MethodReference target) {}

    public List<Bridge> getBridges() {
        return bridges;
    }

    public void buildBridges(Consumer<String> reportClash) {
        if (baseType == null && interfaces.isEmpty()) {
            return;
        }
        // Member lookup hides overridden declarations. We need every Java descriptor,
        // including distinct erasures that specialize to the same script signature.
        List<MethodReference> classMethods = new ArrayList<>();
        Set<SType> visited = new HashSet<>();
        List<MethodReference> allMethods = new ArrayList<>();
        for (SType type = this; type != null; type = type.getBaseType()) {
            for (MethodReference method : type.getDeclaredMethods()) {
                if (type == this || isBridgeCandidate(method)) {
                    classMethods.add(method);
                }
            }
            for (SType iface : type.getInterfaces()) {
                // Repeating a raw interface already implemented by the base adds no contract.
                if (!(type instanceof SDeclaredType declared) || !declared.getBaseType().isInstanceOf(iface)) {
                    collectInterfaceMethods(iface, visited, allMethods);
                }
            }
        }
        allMethods.addAll(classMethods);
        for (MethodReference method : allMethods) {
            if (!(method instanceof NativeMethodReference contract) || contract.isStatic() || !contract.requiresBridge()) {
                continue;
            }
            // A more specific Java declaration can hide an inherited bridge from script lookup.
            if (methods.stream().anyMatch(m -> occupiesBridge(m, contract))) {
                reportClash.accept(contract.getName());
                return;
            }
            MethodReference target = classMethods.stream()
                    .filter(m -> !m.isStatic() && !reducesVisibility(m.getVisibility(), contract.getVisibility()))
                    .filter(m -> matchesBridgeTarget(m, contract))
                    .findFirst().orElse(null);
            if (target == null || target.isAbstract()) {
                continue;
            }

            Method erased = contract.getUnderlying();
            if (target instanceof NativeMethodReference javaTarget &&
                    (signatureMatches(javaTarget.getUnderlying(), contract) ||
                            erased.getDeclaringClass().isAssignableFrom(javaTarget.getUnderlying().getDeclaringClass()))) {
                // A Java class already implementing the contract supplies its own bridges.
                // TODO: Check inherited bridges against newly added interfaces too.
                // A Consumer<String> bridge can appear to implement a non-generic interface
                // declaring accept(Object), but it casts every argument to String.
                continue;
            }
            if (allMethods.stream().anyMatch(other -> occupiesBridge(other, contract) &&
                    (other.isStatic() || !matchesBridgeTarget(target, other)))) {
                reportClash.accept(contract.getName());
                return;
            }
            if (!hasBridge(contract)) {
                bridges.add(new Bridge(erased, target));
            }
        }
    }

    private static void collectInterfaceMethods(SType type, Set<SType> visited, List<MethodReference> methods) {
        if (visited.add(type)) {
            for (MethodReference method : type.getDeclaredMethods()) {
                if (!method.isStatic() && isBridgeCandidate(method)) {
                    methods.add(method);
                }
            }
            for (SType parent : type.getInterfaces()) {
                collectInterfaceMethods(parent, visited, methods);
            }
        }
    }

    private static boolean isBridgeCandidate(MethodReference method) {
        // Custom types can expose javac bridges for visibility. They are forwarding
        // methods, not independent contracts or implementations.
        return method.getVisibility() != Visibility.PRIVATE &&
                !(method instanceof NativeMethodReference nativeMethod && nativeMethod.getUnderlying().isBridge());
    }

    private static boolean matchesBridgeTarget(MethodReference target, MethodReference contract) {
        // A Java override can narrow the return type. The script declaration is
        // checked against that override, but also needs to serve its wider contracts.
        return target.getName().equals(contract.getName()) &&
                contract.matchesOverrideParameters(target.getParameterTypes()) &&
                (contract.matchesOverrideReturn(target.getReturn()) || target.getReturn().isInstanceOf(contract.getReturn()));
    }

    private static boolean occupiesBridge(MethodReference method, NativeMethodReference contract) {
        if (method instanceof NativeMethodReference nativeMethod) {
            return signatureMatches(nativeMethod.getUnderlying(), contract);
        }
        return contract.getName().equals(method.getName()) &&
                contract.hasSameErasedParameters(method.getParameterTypes()) &&
                method.getReturn().hasErasure(contract.getUnderlying().getReturnType());
    }

    private boolean hasBridge(NativeMethodReference contract) {
        for (Bridge bridge : bridges) {
            if (signatureMatches(bridge.contract(), contract) &&
                    !reducesVisibility(bridge.target().getVisibility(), contract.getVisibility())) {
                return true;
            }
        }
        return baseType instanceof SDeclaredType base && base.hasBridge(contract);
    }

    public boolean hasConcreteImplementation(MethodReference contract) {
        if (contract instanceof NativeMethodReference nativeContract && hasBridge(nativeContract)) {
            return true;
        }
        Implementation classImplementation = findClassImplementation(
                contract,
                new HashSet<>(),
                new HashSet<>());
        if (classImplementation != Implementation.NONE) {
            return classImplementation == Implementation.CONCRETE;
        }

        Map<Class<?>, Implementation> interfaceImplementations = new LinkedHashMap<>();
        collectInterfaceImplementations(
                contract,
                interfaceImplementations,
                new HashSet<>(),
                new HashSet<>(),
                new HashSet<>());

        List<Map.Entry<Class<?>, Implementation>> maximallySpecific = interfaceImplementations.entrySet().stream()
                .filter(candidate -> interfaceImplementations.keySet().stream()
                        .filter(other -> other != candidate.getKey())
                        .noneMatch(other -> candidate.getKey().isAssignableFrom(other)))
                .toList();
        return maximallySpecific.size() == 1 &&
                maximallySpecific.getFirst().getValue() == Implementation.CONCRETE;
    }

    public DeclaredUnaryOperationReference addUnaryOperation(UnaryOperator operator, SMethodFunction functionType) {
        DeclaredUnaryOperationReference operation = new DeclaredUnaryOperationReference(this, operator, functionType);
        unaryOperations.add(operation);
        return operation;
    }

    public DeclaredBinaryOperationReference addBinaryOperation(BinaryOperator operator, SMethodFunction functionType) {
        DeclaredBinaryOperationReference operation = new DeclaredBinaryOperationReference(this, operator, functionType);
        binaryOperations.add(operation);
        return operation;
    }

    public SType getBaseType() {
        return baseType != null ? baseType : SJavaObject.instance;
    }

    public void clearBaseType() {
        this.baseType = null;
    }

    public void setBaseType(SType type) {
        this.baseType = type;
    }

    public void addInterface(SType type) {
        interfaces.add(type);
    }

    public List<SType> getInterfaces() {
        return interfaces;
    }

    // returns how many SDeclaredType's are in inheritance chain
    public int getInheritanceDepth() {
        if (baseType instanceof SDeclaredType base) {
            return 1 + base.getInheritanceDepth();
        } else {
            return 0;
        }
    }

    @Override
    public boolean isInstanceOf(SType other) {
        if (other instanceof JavaTypeContext.CapturedType || other instanceof SIntersectionType) {
            return other.isAssignableFrom(this);
        }
        if (equals(other)) {
            return true;
        }
        if (baseType != null && baseType.isInstanceOf(other)) {
            return true;
        }
        if (interfaces.stream().anyMatch(i -> i.isInstanceOf(other))) {
            return true;
        }
        return !other.isSyntheticType() && other.equals(SJavaObject.instance);
    }

    @Override
    public String getInternalName() {
        if (internalName == null) {
            throw new InternalException();
        }
        return internalName;
    }

    @Override
    public Class<?> getJavaClass() {
        if (clazz == null) {
            throw new InternalException();
        } else {
            return clazz;
        }
    }

    @Override
    public boolean isAssignableFrom(SType other) {
        if (other == this) {
            return true;
        }
        if (other instanceof SDeclaredType declaredType && declaredType.baseType != null) {
            return isAssignableFrom(declaredType.baseType);
        }
        if (other instanceof SDeclaredType declaredType) {
            return declaredType.interfaces.stream().anyMatch(this::isAssignableFrom);
        }
        return false;
    }

    @Override
    public String getDescriptor() {
        if (internalName == null) {
            throw new InternalException();
        } else {
            return Type.getObjectType(internalName).getDescriptor();
        }
    }

    @Override
    public List<ConstructorReference> getConstructors() {
        return constructors;
    }

    @Override
    public List<UnaryOperation> getUnaryOperations() {
        return new ArrayList<>(unaryOperations.stream().map(OverloadUnaryOperation::new).toList());
    }

    @Override
    public List<BinaryOperation> getBinaryOperations() {
        List<BinaryOperation> operations = new ArrayList<>();
        operations.addAll(binaryOperations.stream().map(OverloadBinaryOperation::new).toList());
        operations.addAll(super.getBinaryOperations());
        return operations;
    }

    @Override
    public List<PropertyReference> getDeclaredProperties() {
        return properties;
    }

    @Override
    public List<MethodReference> getDeclaredMethods() {
        return methods;
    }

    private Implementation findClassImplementation(
            MethodReference contract,
            Set<SDeclaredType> visitedDeclaredTypes,
            Set<Class<?>> visitedJavaTypes
    ) {
        if (!visitedDeclaredTypes.add(this)) {
            return Implementation.NONE;
        }

        Implementation implementation = findDeclaredImplementation(methods, contract);
        if (implementation != Implementation.NONE) {
            return implementation;
        }

        // An interface may redeclare a method implemented by the implicit Object base.
        return findClassImplementation(getBaseType(), contract, visitedDeclaredTypes, visitedJavaTypes);
    }

    private static Implementation findClassImplementation(
            SType type,
            MethodReference contract,
            Set<SDeclaredType> visitedDeclaredTypes,
            Set<Class<?>> visitedJavaTypes
    ) {
        if (type instanceof SDeclaredType declaredType) {
            return declaredType.findClassImplementation(contract, visitedDeclaredTypes, visitedJavaTypes);
        }
        if (type instanceof SClassType || type instanceof SCustomType) {
            return findJavaClassImplementation(type.getJavaClass(), contract, visitedJavaTypes);
        }
        return Implementation.NONE;
    }

    private static Implementation findJavaClassImplementation(
            Class<?> clazz,
            MethodReference contract,
            Set<Class<?>> visitedJavaTypes
    ) {
        if (clazz.isInterface() || !visitedJavaTypes.add(clazz)) {
            return Implementation.NONE;
        }

        Implementation implementation = findDeclaredJavaImplementation(clazz, contract);
        if (implementation != Implementation.NONE) {
            return implementation;
        }

        Class<?> superclass = clazz.getSuperclass();
        if (superclass != null) {
            return findJavaClassImplementation(superclass, contract, visitedJavaTypes);
        }
        return Implementation.NONE;
    }

    private void collectInterfaceImplementations(
            MethodReference contract,
            Map<Class<?>, Implementation> implementations,
            Set<SDeclaredType> visitedDeclaredTypes,
            Set<Class<?>> visitedJavaClasses,
            Set<Class<?>> visitedJavaInterfaces
    ) {
        if (!visitedDeclaredTypes.add(this)) {
            return;
        }

        for (SType interfaceType : interfaces) {
            collectInterfaceImplementations(
                    interfaceType,
                    contract,
                    implementations,
                    visitedDeclaredTypes,
                    visitedJavaClasses,
                    visitedJavaInterfaces);
        }

        if (baseType != null) {
            collectClassInterfaceImplementations(
                    baseType,
                    contract,
                    implementations,
                    visitedDeclaredTypes,
                    visitedJavaClasses,
                    visitedJavaInterfaces);
        }
    }

    private static void collectClassInterfaceImplementations(
            SType type,
            MethodReference contract,
            Map<Class<?>, Implementation> implementations,
            Set<SDeclaredType> visitedDeclaredTypes,
            Set<Class<?>> visitedJavaClasses,
            Set<Class<?>> visitedJavaInterfaces
    ) {
        if (type instanceof SDeclaredType declaredType) {
            declaredType.collectInterfaceImplementations(
                    contract,
                    implementations,
                    visitedDeclaredTypes,
                    visitedJavaClasses,
                    visitedJavaInterfaces);
        } else if (type instanceof SClassType || type instanceof SCustomType) {
            collectJavaClassInterfaceImplementations(
                    type.getJavaClass(),
                    contract,
                    implementations,
                    visitedJavaClasses,
                    visitedJavaInterfaces);
        }
    }

    private static void collectJavaClassInterfaceImplementations(
            Class<?> clazz,
            MethodReference contract,
            Map<Class<?>, Implementation> implementations,
            Set<Class<?>> visitedJavaClasses,
            Set<Class<?>> visitedJavaInterfaces
    ) {
        if (clazz.isInterface() || !visitedJavaClasses.add(clazz)) {
            return;
        }

        for (Class<?> interfaceClass : clazz.getInterfaces()) {
            collectJavaInterfaceImplementations(
                    interfaceClass,
                    contract,
                    implementations,
                    visitedJavaInterfaces);
        }

        Class<?> superclass = clazz.getSuperclass();
        if (superclass != null) {
            collectJavaClassInterfaceImplementations(
                    superclass,
                    contract,
                    implementations,
                    visitedJavaClasses,
                    visitedJavaInterfaces);
        }
    }

    private static void collectInterfaceImplementations(
            SType type,
            MethodReference contract,
            Map<Class<?>, Implementation> implementations,
            Set<SDeclaredType> visitedDeclaredTypes,
            Set<Class<?>> visitedJavaClasses,
            Set<Class<?>> visitedJavaInterfaces
    ) {
        if (type instanceof SDeclaredType declaredType) {
            declaredType.collectInterfaceImplementations(
                    contract,
                    implementations,
                    visitedDeclaredTypes,
                    visitedJavaClasses,
                    visitedJavaInterfaces);
        } else if (type instanceof SClassType || type instanceof SCustomType) {
            collectJavaInterfaceImplementations(
                    type.getJavaClass(),
                    contract,
                    implementations,
                    visitedJavaInterfaces);
        }
    }

    private static void collectJavaInterfaceImplementations(
            Class<?> interfaceClass,
            MethodReference contract,
            Map<Class<?>, Implementation> implementations,
            Set<Class<?>> visitedJavaInterfaces
    ) {
        if (!interfaceClass.isInterface() || !visitedJavaInterfaces.add(interfaceClass)) {
            return;
        }

        Implementation implementation = findDeclaredJavaImplementation(interfaceClass, contract);
        if (implementation != Implementation.NONE) {
            implementations.put(interfaceClass, implementation);
        }

        for (Class<?> parentInterface : interfaceClass.getInterfaces()) {
            collectJavaInterfaceImplementations(
                    parentInterface,
                    contract,
                    implementations,
                    visitedJavaInterfaces);
        }
    }

    private static Implementation findDeclaredJavaImplementation(Class<?> clazz, MethodReference contract) {
        Implementation implementation = Implementation.NONE;
        for (Method method : clazz.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || !signatureMatches(method, contract)) {
                continue;
            }

            NativeMethodReference reference = new NativeMethodReference(method);
            if (reducesVisibility(reference.getVisibility(), contract.getVisibility())) {
                continue;
            }

            implementation = Implementation.combine(
                    implementation,
                    Modifier.isAbstract(method.getModifiers()) ?
                            Implementation.ABSTRACT :
                            Implementation.CONCRETE);
        }
        return implementation;
    }

    private static Implementation findDeclaredImplementation(
            List<MethodReference> methods,
            MethodReference contract
    ) {
        Implementation implementation = Implementation.NONE;
        for (MethodReference method : methods) {
            if (method.isStatic() || !signatureMatches(method, contract)) {
                continue;
            }
            if (reducesVisibility(method.getVisibility(), contract.getVisibility())) {
                continue;
            }

            implementation = Implementation.combine(
                    implementation,
                    method.isAbstract() ? Implementation.ABSTRACT : Implementation.CONCRETE);
        }
        return implementation;
    }

    private static boolean signatureMatches(Method method, MethodReference contract) {
        if (!method.getName().equals(contract.getName())) {
            return false;
        }

        if (contract instanceof NativeMethodReference nativeContract) {
            Method contractMethod = nativeContract.getUnderlying();
            return method.getReturnType() == contractMethod.getReturnType() &&
                    Arrays.equals(method.getParameterTypes(), contractMethod.getParameterTypes());
        }

        return SType.fromJavaType(method.getReturnType()).equals(contract.getReturn()) &&
                Arrays.stream(method.getParameterTypes())
                        .map(SType::fromJavaType)
                        .toList()
                        .equals(contract.getParameterTypes());
    }

    private static boolean signatureMatches(MethodReference method, MethodReference contract) {
        return method.getName().equals(contract.getName()) &&
                contract.matchesOverrideReturn(method.getReturn()) &&
                contract.matchesOverrideParameters(method.getParameterTypes());
    }

    private static boolean reducesVisibility(Visibility visibility, Visibility contractVisibility) {
        return switch (contractVisibility) {
            case PUBLIC -> visibility != Visibility.PUBLIC;
            case PROTECTED -> visibility == Visibility.PRIVATE;
            case PRIVATE -> false;
        };
    }

    @Override
    public String toString() {
        return name;
    }

    private enum Implementation {
        NONE,
        ABSTRACT,
        CONCRETE;

        private static Implementation combine(Implementation first, Implementation second) {
            if (first == CONCRETE || second == CONCRETE) {
                return CONCRETE;
            }
            if (first == ABSTRACT || second == ABSTRACT) {
                return ABSTRACT;
            }
            return NONE;
        }
    }
}