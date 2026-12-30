package com.zergatul.scripting.tests.type;

import com.zergatul.scripting.type.*;
import com.zergatul.scripting.type.TypeSignature.*;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.lang.reflect.TypeVariable;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static com.zergatul.scripting.type.TypeSignature.fromJava;
import static com.zergatul.scripting.type.TypeSignature.of;
import static org.junit.jupiter.api.Assertions.*;

public class TypeSignatureTests {

    @Test
    public void parameterizedIdentityTest() throws Exception {
        SType strings = field("strings").toType();
        SType same = new Parameterized(List.class, null, List.of(of(SString.instance))).toType();
        SType integers = field("integers").toType();
        SType raw = fromJava(List.class).toType();

        assertEquals(strings, same);
        assertEquals(3, new HashSet<>(List.of(strings, same, integers, raw)).size());
        assertFalse(strings.isAssignableFrom(integers));
        assertFalse(strings.isAssignableFrom(raw));
        assertTrue(raw.isAssignableFrom(strings));
        assertTrue(strings.isInstanceOf(SJavaObject.instance));
        assertTrue(strings.isAssignableFrom(same));
        assertEquals(raw.getDescriptor(), strings.getDescriptor());
        assertEquals(raw.getDescriptor(), integers.getDescriptor());
        assertEquals("Java::java.util.List<string>", strings.toString());
        assertEquals(field("strings"), of(strings));
    }

    @Test
    public void parameterizedArrayAssignmentTest() throws Exception {
        SArrayType strings = new SArrayType(field("strings").toType());
        SArrayType integers = new SArrayType(field("integers").toType());
        SArrayType raw = new SArrayType(fromJava(List.class).toType());
        assertFalse(integers.isInstanceOf(strings));
        assertFalse(strings.isCompatibleWith(raw));
        assertFalse(new SArrayType(strings).isAssignableFrom(new SArrayType(integers)));
        assertTrue(strings.isAssignableFrom(new SArrayType(field("strings").toType())));
        assertTrue(raw.isAssignableFrom(strings));
        assertTrue(fromJava(Object[][].class).toType().isAssignableFrom(fromJava(String[][].class).toType()));
    }

    @Test
    public void customAndArrayTypeHashTest() {
        SType first = fromJava(Custom.class).toType();
        SType second = fromJava(Custom.class).toType();
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertTrue(Set.of(new SArrayType(first)).contains(new SArrayType(second)));
    }

    @Test
    public void javaArgumentsAreBoxedTest() throws Exception {
        Parameterized integers = new Parameterized(List.class, null, List.of(of(SInt.instance)));
        assertEquals(field("integers"), integers);
        assertSame(SInt.instance.getBoxed(), integers.arguments().getFirst().toType());
        assertEquals(field("arrays"), new Parameterized(List.class, null, List.of(of(new SArrayType(SInt.instance)))));

        TypeVariable<?> element = List.class.getTypeParameters()[0];
        assertSame(SInt.instance.getBoxed(), fromJava(element).substitute(integers.bindings()).toType());
        assertEquals(Integer[].class, new Array(fromJava(element)).substitute(integers.bindings()).toType().getJavaClass());
        assertEquals(int[].class, field("arrays").arguments().getFirst().toType().getJavaClass());
    }

    @Test
    public void nestedSubstitutionTest() throws Exception {
        TypeSignature open = fromJava(Container.class.getDeclaredField("nested").getGenericType());
        assertFalse(open.isClosed());
        assertThrows(IllegalStateException.class, open::toType);
        TypeSignature closed = open.substitute(field("container").bindings());
        assertTrue(closed.isClosed());
        assertEquals(field("nested"), closed);
        assertEquals(closed, of(closed.toType()));
    }

    @Test
    public void methodVariableShadowsClassVariableTest() throws Exception {
        Variable methodT = (Variable) fromJava(Container.class.getDeclaredMethod("shadow").getGenericReturnType());
        Variable classT = (Variable) fromJava(Container.class.getTypeParameters()[0]);
        assertNotEquals(methodT, classT);
        assertEquals(methodT, methodT.substitute(field("container").bindings()));
        assertEquals(of(SString.instance), classT.substitute(field("container").bindings()));
        assertSame(SInt.instance.getBoxed(), methodT.substitute(Map.of(methodT.parameter(), of(SInt.instance))).toType());
    }

    @Test
    public void inheritanceSubstitutionTest() throws Exception {
        TypeSignature base = fromJava(Derived.class.getGenericSuperclass()).substitute(field("derived").bindings());
        TypeSignature member = fromJava(Container.class.getDeclaredField("element").getGenericType());
        assertEquals(field("strings"), member.substitute(((Parameterized) base).bindings()));
    }

    @Test
    public void recursiveAndIntersectionBoundsTest() throws Exception {
        Variable t = (Variable) fromJava(Recursive.class.getTypeParameters()[0]);
        assertEquals(List.of(fromJava(Number.class), new Parameterized(Comparable.class, null, List.of(t)),
                fromJava(Serializable.class)), t.bounds());
        assertEquals(field("comparable"), t.bounds().get(1).substitute(Map.of(t.parameter(), of(SInt.instance))));
    }

    @Test
    public void simultaneousSubstitutionTest() throws Exception {
        TypeSignature element = fromJava(Container.class.getTypeParameters()[0]);
        Parameterized recursive = (Parameterized) fromJava(Container.class.getDeclaredField("recursive").getGenericType());
        assertEquals(recursive.arguments().getFirst(), element.substitute(recursive.bindings()));
    }

    @Test
    public void wildcardBoundsTest() throws Exception {
        TypeSignature open = fromJava(Container.class.getDeclaredField("callback").getGenericType());
        assertFalse(open.isClosed());
        Parameterized closed = (Parameterized) open.substitute(field("container").bindings());
        assertEquals(field("callback"), closed);
        assertEquals("Java::java.util.function.Function<? super string, ? extends Java::java.util.List<string>>", closed.toString());
        assertEquals("Java::java.util.List<?>", field("unknown").toString());
        assertNotEquals(field("unknown"), field("objects"));
        assertThrows(IllegalStateException.class, closed.arguments().getFirst()::toType);
    }

    @Test
    public void wildcardCaptureRequiredTest() throws Exception {
        var bindings = field("wildcardContainer").bindings();
        for (String name : List.of("nested", "callback", "recursive")) {
            TypeSignature member = fromJava(Container.class.getDeclaredField(name).getGenericType());
            assertThrows(IllegalArgumentException.class, () -> member.substitute(bindings));
        }
        TypeSignature wildcard = field("unknown").arguments().getFirst();
        assertThrows(IllegalArgumentException.class, () -> new Array(wildcard));
        assertThrows(IllegalArgumentException.class, () -> new Wildcard(wildcard, null));
        assertThrows(IllegalArgumentException.class, () -> new Wildcard(of(SJavaObject.instance), wildcard));
    }

    @Test
    public void primitiveWildcardBoundsTest() {
        TypeSignature primitive = of(SInt.instance);
        TypeSignature boxed = fromJava(Integer.class);
        assertEquals(boxed, new Wildcard(primitive, null).upperBound());
        assertEquals(boxed, new Wildcard(of(SJavaObject.instance), primitive).lowerBound());
    }

    @Test
    public void invalidOwnerTest() throws Exception {
        var args = List.of(of(SString.instance));
        Parameterized wrong = field("derived");
        Parameterized container = field("container");
        assertThrows(IllegalArgumentException.class, () -> new Parameterized(Container.Inner.class, null, args));
        assertThrows(IllegalArgumentException.class, () -> new Parameterized(Container.EmptyInner.Deep.class, null, args));
        assertThrows(IllegalArgumentException.class, () -> new Parameterized(Container.Inner.class, wrong, args));
        assertThrows(IllegalArgumentException.class, () -> new Parameterized(Container.Static.class, container, args));
        assertTrue(new Parameterized(Container.Static.class, null, args).isClosed());
    }

    @Test
    public void enclosingTypeBindingsTest() throws Exception {
        Parameterized inner = field("inner");
        assertNotEquals(inner.toType(), field("otherInner").toType());
        TypeSignature pair = fromJava(Container.Inner.class.getDeclaredField("pair").getGenericType());
        assertEquals(field("pair"), pair.substitute(inner.bindings()));
        assertEquals(field("container"), field("emptyInner").owner());
        assertEquals(field("container").bindings(), field("emptyInner").bindings());
    }

    @Test
    public void scriptClassBeforeCodeGenerationTest() throws Exception {
        SDeclaredType player = new SDeclaredType("Player");
        Parameterized owner = new Parameterized(Container.class, null, List.of(of(player)));
        TypeSignature member = fromJava(Container.class.getDeclaredField("element").getGenericType());
        assertSame(player, member.substitute(owner.bindings()).toType());
        assertEquals(owner, of(owner.toType()));
        TypeSignature lists = new Parameterized(List.class, null, List.of(of(player)));
        assertEquals("[Ljava/util/List;", new Array(lists).toType().getDescriptor());
        Parameterized arrays = new Parameterized(List.class, null, List.of(new Array(of(player))));
        assertEquals("Ljava/util/List;", arrays.toType().getDescriptor());
        assertNotEquals(owner, new Parameterized(Container.class, null, List.of(of(new SDeclaredType("Player")))));
    }

    @Test
    public void javaVoidAndFutureTest() throws Exception {
        assertEquals(Void.class, field("future").arguments().getFirst().toType().getJavaClass());
        assertNotEquals(field("future"), fromJava(CompletableFuture.class));
        assertNotEquals(fromJava(Void.class), fromJava(void.class));
    }

    @Test
    public void interopProjectionTest() throws Exception {
        SType future = SType.fromJavaType(TypeSignatureTests.class.getDeclaredField("future").getGenericType());
        assertEquals(field("future"), of(future));
        assertThrows(IllegalArgumentException.class, () -> of(SType.fromJavaType(CompletableFuture.class)));
        assertEquals(field("callback"), of(SType.fromJavaType(TypeSignatureTests.class.getDeclaredField("callback").getGenericType())));
    }

    @Test
    public void recursiveGenericCallbackTest() throws Exception {
        SType type = SType.fromJavaType(RecursiveCallback.class.getMethod("next", Object.class).getGenericReturnType());
        assertEquals(RecursiveCallback.class, type.getJavaClass());
        assertEquals(RecursiveCallback.class, type.getCallableType().getReturnType().getJavaClass());
    }

    private interface RecursiveCallback<T> {
        <R> RecursiveCallback<R> next(T input);
    }

    @Test
    public void argumentValidationTest() {
        assertThrows(IllegalArgumentException.class, () -> new Parameterized(Map.class, null, List.of(of(SString.instance))));
        assertThrows(IllegalArgumentException.class, () -> new Parameterized(List.class, null, List.of(of(SVoidType.instance))));
        List<TypeSignature> args = new ArrayList<>(List.of(of(SString.instance)));
        Parameterized list = new Parameterized(List.class, null, args);
        args.clear();
        assertEquals(1, list.arguments().size());
        assertThrows(UnsupportedOperationException.class, () -> list.arguments().clear());
    }

    private static Parameterized field(String name) throws NoSuchFieldException {
        return (Parameterized) fromJava(TypeSignatureTests.class.getDeclaredField(name).getGenericType());
    }

    private List<String> strings;
    private List<Integer> integers;
    private List<int[]> arrays;
    private List<?> unknown;
    private List<Object> objects;
    private Map<String, List<String[]>> nested;
    private Function<? super String, ? extends List<String>> callback;
    private Comparable<Integer> comparable;
    private CompletableFuture<Void> future;
    private Container<String> container;
    private Container<?> wildcardContainer;
    private Derived<String> derived;
    private Container<String>.Inner<Integer> inner;
    private Container<Object>.Inner<Integer> otherInner;
    private Container<String>.EmptyInner emptyInner;
    private Map<String, Integer> pair;

    private static class Container<T> {
        T element;
        Map<String, List<T[]>> nested;
        Function<? super T, ? extends List<T>> callback;
        Container<List<T>> recursive;
        <T> T shadow() { return null; }

        class Inner<U> {
            Map<T, U> pair;
        }

        class EmptyInner {
            class Deep<V> {}
        }

        static class Static<V> {}
    }

    @CustomType(name = "Custom")
    private static class Custom {}

    private static class Derived<T> extends Container<List<T>> {}

    private static class Recursive<T extends Number & Comparable<T> & Serializable> {}
}