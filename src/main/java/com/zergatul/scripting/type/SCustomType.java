package com.zergatul.scripting.type;

import com.zergatul.scripting.*;
import com.zergatul.scripting.type.operation.*;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

import static org.objectweb.asm.Opcodes.*;

public class SCustomType extends SReferenceType {

    private final Class<?> clazz;
    private final SClassType javaType;
    private final CustomType annotation;
    private final Lazy<List<UnaryOperation>> unaryOperations = new Lazy<>(this::getUnaryOperationsInternal);
    private final Lazy<List<BinaryOperation>> binaryOperations = new Lazy<>(this::getBinaryOperationsInternal);
    private final Lazy<List<PropertyReference>> instanceProperties;
    private final Lazy<List<MethodReference>> instanceMethods;
    private final Lazy<List<IndexOperation>> indexes;
    private final Lazy<List<MethodReference>> staticMethods;
    private final Lazy<List<PropertyReference>> staticProperties;

    public SCustomType(Class<?> clazz) {
        this(SClassType.create(clazz));
    }

    public SCustomType(SClassType javaType) {
        this.javaType = javaType;
        Class<?> clazz = javaType.getJavaClass();
        CustomType annotation = clazz.getAnnotation(CustomType.class);
        if (annotation == null) {
            throw new InternalException("Custom type should annotated with @CustomType.");
        }

        this.clazz = clazz;
        this.annotation = annotation;
        this.instanceProperties = new Lazy<>(this::loadInstanceProperties);
        this.instanceMethods = new Lazy<>(this::loadInstanceMethods);
        this.indexes = new Lazy<>(this::loadIndexes);
        this.staticMethods = new Lazy<>(this::loadStaticMethods);
        this.staticProperties = new Lazy<>(this::loadStaticProperties);
    }

    @Override
    public SCustomType capture() {
        SClassType captured = javaType.capture();
        return captured == javaType ? this : new SCustomType(captured);
    }

    public SClassType javaType() {
        return javaType;
    }

    @Override
    public boolean isAssignableFrom(SType other) {
        return javaType.isAssignableFrom(other);
    }

    @Override
    public int hashCode() {
        return javaType.hashCode();
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof SCustomType other) {
            return other.javaType.equals(javaType);
        } else {
            return false;
        }
    }

    @Override
    public Class<?> getJavaClass() {
        return this.clazz;
    }

    @Override
    public @Nullable SType getBaseType() {
        return javaType.getBaseType();
    }

    @Override
    public List<SType> getInterfaces() {
        return javaType.getInterfaces();
    }

    @Override
    public boolean isAbstract() {
        return Modifier.isAbstract(clazz.getModifiers());
    }

    @Override
    public List<UnaryOperation> getUnaryOperations() {
        return unaryOperations.value();
    }

    private List<UnaryOperation> getUnaryOperationsInternal() {
        List<UnaryOperation> operations = new ArrayList<>();

        Arrays.stream(this.clazz.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .filter(m -> Modifier.isStatic(m.getModifiers()))
                .filter(m -> m.isAnnotationPresent(UnaryOperatorMethod.class))
                .map(m -> OverloadUnaryOperation.fromMethod(this, m))
                .filter(Objects::nonNull)
                .forEach(operations::add);

        return Collections.unmodifiableList(operations);
    }

    @Override
    public List<BinaryOperation> getBinaryOperations() {
        return binaryOperations.value();
    }

    private List<BinaryOperation> getBinaryOperationsInternal() {
        List<BinaryOperation> operations = new ArrayList<>();

        Arrays.stream(this.clazz.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .filter(m -> Modifier.isStatic(m.getModifiers()))
                .filter(m -> m.isAnnotationPresent(BinaryOperatorMethod.class))
                .map(m -> OverloadBinaryOperation.fromMethod(this, m))
                .filter(Objects::nonNull)
                .forEach(operations::add);

        operations.addAll(super.getBinaryOperations());
        return Collections.unmodifiableList(operations);
    }

    @Override
    public List<ConstructorReference> getConstructors() {
        return Arrays.stream(clazz.getDeclaredConstructors())
                .filter(c -> !c.isSynthetic())
                .map(c -> new NativeConstructorReference(c, javaType))
                .map(c -> (ConstructorReference) c)
                .toList();
    }

    @Override
    public List<PropertyReference> getDeclaredProperties() {
        List<PropertyReference> properties = new ArrayList<>(instanceProperties.value());
        properties.addAll(staticProperties.value());
        return properties;
    }

    @Override
    public List<MethodReference> getDeclaredMethods() {
        List<MethodReference> methods = new ArrayList<>(instanceMethods.value());
        methods.addAll(staticMethods.value());
        return methods;
    }

    @Override
    public List<IndexOperation> getIndexOperations() {
        return indexes.value();
    }

    @Override
    public String toString() {
        TypeSignature.Parameterized signature = javaType.getSignature();
        if (signature == null || signature.arguments().isEmpty()) {
            return annotation.name();
        }
        return annotation.name() + signature.arguments().stream()
                .map(Object::toString)
                .collect(java.util.stream.Collectors.joining(", ", "<", ">"));
    }

    private List<PropertyReference> loadInstanceProperties() {
        List<PropertyReference> list = new ArrayList<>();

        for (Field field : clazz.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            if (!Modifier.isPublic(field.getModifiers())) {
                continue;
            }
            list.add(new FieldPropertyReference(field, javaType.context()));
        }

        Map<String, Method> getters = new HashMap<>();
        Map<String, Method> setters = new HashMap<>();
        for (Method method : clazz.getMethods()) {
            if (Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            if (method.getDeclaringClass() == Object.class) {
                continue;
            }
            Getter getter = method.getAnnotation(Getter.class);
            if (getter != null) {
                if (list.stream().anyMatch(p -> p.getName().equals(getter.name())) || getters.containsKey(getter.name())) {
                    throw new InternalException(String.format("Method %s has invalid @Getter.", method.getName()));
                }
                getters.put(getter.name(), method);
            }
            Setter setter = method.getAnnotation(Setter.class);
            if (setter != null) {
                if (getter == null && method.isAnnotationPresent(PropertyDescription.class)) {
                    throw new InternalException(String.format("Method %s has invalid @PropertyDescription. It should be placed on @Getter method.", method.getName()));
                }
                if (list.stream().anyMatch(p -> p.getName().equals(setter.name())) || setters.containsKey(setter.name())) {
                    throw new InternalException(String.format("Method %s has invalid @Setter.", method.getName()));
                }
                setters.put(setter.name(), method);
            }
        }

        for (Map.Entry<String, Method> entry : getters.entrySet()) {
            String name = entry.getKey();
            Method getter = entry.getValue();
            Method setter = setters.get(name);
            validateProperty(getter, setter);
            JavaTypeContext context = javaType.asSupertype(getter.getDeclaringClass()).context();
            SType resolved = context.resolve(getter.getGenericReturnType());
            SType type = JavaTypeContext.read(resolved, getter.getReturnType());
            if (type != resolved && !(resolved instanceof JavaTypeContext.CapturedType)) {
                setter = null;
            }
            list.add(new AnnotatedPropertyReference(name, type, resolved, getter, setter));
        }

        return list;
    }

    private List<MethodReference> loadInstanceMethods() {
        Method[] declared = clazz.getDeclaredMethods();
        return Arrays.stream(declared)
                // A covariant return can produce two methods with identical parameters.
                // Keep visibility bridges that expose a method from a non-public base.
                .filter(m -> !m.isBridge() || Arrays.stream(declared).noneMatch(other ->
                        !other.isBridge() && other.getName().equals(m.getName()) &&
                        Arrays.equals(other.getParameterTypes(), m.getParameterTypes())))
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .filter(m -> !Modifier.isStatic(m.getModifiers()))
                .filter(m -> m.getDeclaringClass() != Object.class)
                .filter(m -> !m.isAnnotationPresent(Getter.class))
                .filter(m -> !m.isAnnotationPresent(Setter.class))
                .filter(m -> !m.isAnnotationPresent(IndexGetter.class))
                .filter(m -> !m.isAnnotationPresent(IndexSetter.class))
                .map(m -> new NativeMethodReference(m, this, javaType.context()))
                .map(r -> (MethodReference) r)
                .toList();
    }

    private List<IndexOperation> loadIndexes() {
        List<IndexOperation> operations = new ArrayList<>();
        for (Method getterMethod : clazz.getMethods()) {
            if (Modifier.isStatic(getterMethod.getModifiers())) {
                continue;
            }
            if (!Modifier.isPublic(getterMethod.getModifiers())) {
                continue;
            }
            if (getterMethod.getDeclaringClass() == Object.class) {
                continue;
            }

            if (!getterMethod.isAnnotationPresent(IndexGetter.class)) {
                continue;
            }

            if (getterMethod.getParameterCount() != 1) {
                throw new InternalException(String.format("Method %s has invalid @IndexGetter. It should have only 1 parameter.", getterMethod.getName()));
            }
            if (getterMethod.getReturnType() == void.class) {
                throw new InternalException(String.format("Method %s has invalid @IndexGetter. It cannot return void.", getterMethod.getName()));
            }
            JavaTypeContext context = javaType.asSupertype(getterMethod.getDeclaringClass()).context();
            SType indexType = context.resolve(getterMethod.getGenericParameterTypes()[0]);
            SType writeType = context.resolve(getterMethod.getGenericReturnType());
            SType returnType = JavaTypeContext.read(writeType, getterMethod.getReturnType());
            if (operations.stream().anyMatch(o -> o.indexType.equals(indexType))) {
                throw new InternalException(String.format("Method %s has invalid @IndexGetter. @IndexGetter for type %s already defined.", getterMethod.getName(), indexType));
            }

            // find corresponding setter
            Method setterMethod = Arrays.stream(this.clazz.getMethods())
                    .filter(m -> !Modifier.isStatic(m.getModifiers()))
                    .filter(m -> Modifier.isPublic(m.getModifiers()))
                    .filter(m -> m.getDeclaringClass() != Object.class)
                    .filter(m -> m.isAnnotationPresent(IndexSetter.class))
                    .filter(m -> {
                        if (m.getParameterCount() != 2) {
                            return false;
                        }
                        java.lang.reflect.Type[] parameters = m.getGenericParameterTypes();
                        JavaTypeContext setter = javaType.asSupertype(m.getDeclaringClass()).context();
                        return setter.resolve(parameters[0]).equals(indexType) && setter.resolve(parameters[1]).equals(writeType);
                    })
                    .findFirst()
                    .orElse(null);

            operations.add(new MethodIndexOperation(getterMethod, setterMethod, indexType, returnType, writeType));
        }

        return operations;
    }

    private List<MethodReference> loadStaticMethods() {
        return Arrays.stream(this.clazz.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .filter(m -> Modifier.isStatic(m.getModifiers()))
                .filter(m -> m.getDeclaringClass() != Object.class)
                .filter(m -> !m.isAnnotationPresent(Getter.class))
                .filter(m -> !m.isAnnotationPresent(Setter.class))
                .filter(m -> !m.isAnnotationPresent(BinaryOperatorMethod.class))
                .map(m -> new NativeMethodReference(m, this, javaType.context()))
                .map(r -> (MethodReference) r)
                .toList();
    }

    private List<PropertyReference> loadStaticProperties() {
        List<PropertyReference> list = new ArrayList<>();

        for (Field field : clazz.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            if (!Modifier.isPublic(field.getModifiers())) {
                continue;
            }
            list.add(new FieldPropertyReference(field));
        }

        return list;
    }

    private void validateProperty(@Nullable Method getter, @Nullable Method setter) {
        if (getter != null) {
            if (getter.getReturnType() == void.class) {
                throw new InternalException();
            }
            if (getter.getParameterCount() != 0) {
                throw new InternalException();
            }
        }

        if (setter != null) {
            if (setter.getReturnType() != void.class) {
                throw new InternalException();
            }
            if (setter.getParameterCount() != 1) {
                throw new InternalException();
            }
        }

        if (getter != null && setter != null) {
            if (!getter.getGenericReturnType().equals(setter.getGenericParameterTypes()[0])) {
                throw new InternalException();
            }
        }
    }

    private static class MethodIndexOperation extends IndexOperation {

        private final Method getterMethod;

        @Nullable
        private final Method setterMethod;

        public MethodIndexOperation(
                Method getterMethod,
                @Nullable Method setterMethod,
                SType indexType,
                SType returnType,
                SType writeType
        ) {
            super(indexType, returnType, writeType);
            this.getterMethod = getterMethod;
            this.setterMethod = setterMethod;
        }

        @Override
        public boolean canGet() {
            return true;
        }

        @Override
        public boolean canSet() {
            return setterMethod != null;
        }

        @Override
        public void compileGet(MethodVisitor visitor) {
            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    Type.getInternalName(getterMethod.getDeclaringClass()),
                    getterMethod.getName(),
                    Type.getMethodDescriptor(getterMethod),
                    false);
            JavaTypeContext.castResult(visitor, getterMethod.getReturnType(), returnType);
        }

        @Override
        public void compileSet(MethodVisitor visitor) {
            if (setterMethod == null) {
                throw new InternalException();
            }

            visitor.visitMethodInsn(
                    INVOKEVIRTUAL,
                    Type.getInternalName(setterMethod.getDeclaringClass()),
                    setterMethod.getName(),
                    Type.getMethodDescriptor(setterMethod),
                    false);
        }
    }
}