package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.ObjectStorage;
import com.zergatul.scripting.type.CustomType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("unchecked")
public class JavaBridgeTests {

    @Test
    public void functionTest() throws Exception {
        Object instance = create("""
                import java.util.function.Function;
                class Test : Function<string, string> {
                    override apply(value: string): string = value.toUpper();
                }
                """);
        Function<Object, Object> raw = (Function<Object, Object>) instance;
        assertEquals("ABC", raw.apply("abc"));
        assertThrows(ClassCastException.class, () -> raw.apply(1));
        Method bridge = instance.getClass().getDeclaredMethod("apply", Object.class);
        assertTrue(bridge.isBridge());
        assertTrue(bridge.isSynthetic());
        assertTrue(Modifier.isPublic(bridge.getModifiers()));
        assertEquals(Object.class, bridge.getReturnType());
        assertFalse(instance.getClass().getDeclaredMethod("apply", String.class).isBridge());
    }

    @Test
    public void scriptTypeTest() {
        Object instance = create("""
                class Test : Java::java.util.function.Function<Test, Test> {
                    override apply(value: Test): Test = value;
                }
                """);
        assertSame(instance, ((Function<Object, Object>) instance).apply(instance));
    }

    @Test
    public void boxedArgumentTest() {
        Object instance = create("""
                import java.lang.Integer;
                class Test : Java::java.util.function.Function<int, int> {
                    override apply(value: Integer): Integer = value;
                }
                """);
        Function<Integer, Integer> function = (Function<Integer, Integer>) instance;
        assertEquals(123, function.apply(123));
        assertNull(function.apply(null));
    }

    @Test
    public void collectionBaseTest() {
        Object instance = create("""
                import java.util.ArrayList;
                class Test : ArrayList<string> {
                    override add(value: string): boolean = base.add(value.toUpper());
                }
                """);
        List<String> list = (List<String>) instance;
        assertTrue(list.add("abc"));
        assertEquals(List.of("ABC"), list);
    }

    @Test
    public void customBaseTest() {
        Root.objects = new ObjectStorage();
        compileWithCustomType(Root.class, CustomBase.class, """
                class Test : CustomBase<string> {
                    override transform(value: string): string = value.toUpper();
                }
                objects.add(new Test());
                """).run();
        assertEquals("ABC", ((CustomBase<String>) Root.objects.list.getFirst()).transform("abc"));
    }

    @Test
    public void protectedBaseMethodTest() throws Exception {
        Object instance = create("""
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$Base;
                class Test : Base<string> {
                    protected override transform(value: string): string = base.transform(value) + "!";
                }
                """);
        assertEquals("abc!", ((Base<String>) instance).call("abc"));
        Method bridge = instance.getClass().getDeclaredMethod("transform", Object.class);
        assertTrue(bridge.isBridge());
        assertTrue(Modifier.isProtected(bridge.getModifiers()));
    }

    @Test
    public void inheritedImplementationTest() {
        for (String code : List.of("""
                class Test : Parent, Java::java.util.function.Supplier<string> {}
                class Parent { get(): string = "parent"; }
                """, """
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$Parent;
                class Test : Parent, Java::java.util.function.Supplier<string> {}
                """)) {
            assertEquals("parent", ((Supplier<?>) create(code)).get());
        }
    }

    @Test
    public void covariantJavaBaseTest() {
        Object instance = create("""
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$StringSource;
                class Test : StringSource, Java::java.util.function.Supplier<string> {}
                """);
        assertEquals("base", ((Supplier<?>) instance).get());
    }

    @Test
    public void covariantInterfaceTest() {
        Object instance = create("""
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$TypedSource;
                class Test : TypedSource<string> {
                    override get(): string = "script";
                }
                """);
        assertEquals("script", ((Source) instance).get());
        assertEquals("script", ((TypedSource<?>) instance).get());
    }

    @Test
    public void customTypeWithJavaBridgeTest() {
        Root.objects = new ObjectStorage();
        compileWithCustomType(Root.class, CustomSupplier.class, """
                class Test : CustomSupplier {}
                objects.add(new Test());
                """).run();
        assertEquals("parent", ((Supplier<?>) Root.objects.list.getFirst()).get());
    }

    @Test
    public void inheritedJavaBridgeMustDispatchToScriptOverrideTest() {
        Object instance = create("""
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$Copier;
                class Test : Copier {
                    override copy(value: string): string = "script " + value;
                }
                """);
        assertEquals("script a", ((Copier) instance).copy("a"));
        assertEquals("script b", ((Copy<String>) instance).copy("b"));
    }

    @Test
    public void distinctAndSharedErasedDescriptorsTest() {
        Object instance = create("""
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$Combined;
                class Test : Combined {
                    override map(x: long, y: float, items: string[]): string[] = [items[0].toUpper()];
                }
                """);
        String[] input = { "abc" };
        assertArrayEquals(new String[] { "ABC" }, ((First<String>) instance).map(1L, 2.0, input));
        assertArrayEquals(new String[] { "ABC" }, ((Second<String>) instance).map(1L, 2.0, input));
        assertArrayEquals(new String[] { "ABC" }, ((Bounded<String>) instance).map(1L, 2.0, input));
        assertEquals(2, Arrays.stream(instance.getClass().getDeclaredMethods()).filter(Method::isBridge).count());
    }

    @Test
    public void inheritedBridgeTest() {
        Object instance = create("""
                class Parent : Java::java.util.function.Consumer<string> {
                    override accept(value: string): void = objects.add(value);
                }
                class Test : Parent {}
                """);
        ((Consumer<String>) instance).accept("hello");
        assertEquals("hello", Root.objects.list.getLast());
        assertFalse(Arrays.stream(instance.getClass().getDeclaredMethods()).anyMatch(Method::isBridge));
    }

    @Test
    public void bridgeClashesTest() {
        for (String code : List.of("""
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$Sink;
                class Test : Java::java.util.function.Consumer<string>, Sink<Java::java.lang.Integer> {
                    override accept(value: string): void {}
                    override accept(value: Java::java.lang.Integer): void {}
                }
                """, """
                class Parent { accept(value: Java::java.lang.Object): void {} }
                class Test : Parent, Java::java.util.function.Consumer<string> {
                    override accept(value: string): void {}
                }
                """, """
                class Parent : Java::java.util.function.Consumer<string> {
                    override accept(value: string): void {}
                }
                class Test : Parent { accept(value: Java::java.lang.Object): void {} }
                """, """
                import com.zergatul.scripting.tests.compiler.JavaBridgeTests$StringConsumer;
                class Test : StringConsumer { accept(value: Java::java.lang.Object): void {} }
                """)) {
            var diagnostics = getDiagnostics(Root.class, code);
            assertEquals(List.of(BinderErrors.InheritedMethodErasureClash.code()), diagnostics.stream().map(d -> d.code).toList(), code);
        }
    }

    private Object create(String code) {
        Root.objects = new ObjectStorage();
        compile(Root.class, code + "objects.add(new Test());").run();
        return Root.objects.list.getFirst();
    }

    public static class Root {
        public static ObjectStorage objects;
    }

    public static class Base<T> {
        public T call(T value) { return transform(value); }
        protected T transform(T value) { return value; }
    }

    @CustomType(name = "CustomBase")
    public static class CustomBase<T> {
        public T transform(T value) { return value; }
    }

    public static class Parent {
        public String get() { return "parent"; }
    }

    public static class ObjectSource {
        public Object get() { return "object"; }
    }

    public static class StringSource extends ObjectSource {
        @Override
        public String get() { return "base"; }
    }

    public interface Source {
        Object get();
    }

    public interface TypedSource<T> extends Source {
        T get();
    }

    @CustomType(name = "CustomSupplier")
    public static class CustomSupplier extends Parent implements Supplier<String> {}

    public interface Copy<T> {
        Object copy(T value);
    }

    public static class StringCopier {
        public String copy(String value) { return "base " + value; }
    }

    public static class Copier extends StringCopier implements Copy<String> {}

    public static class StringConsumer implements Consumer<String> {
        public void accept(String value) {}
    }

    public interface First<T> {
        T[] map(long x, double y, T[] items);
    }

    public interface Second<T> {
        T[] map(long x, double y, T[] items);
    }

    public interface Bounded<T extends CharSequence> {
        T[] map(long x, double y, T[] items);
    }

    public interface Combined extends First<String>, Second<String>, Bounded<String> {}

    public interface Sink<T> {
        void accept(T value);
    }
}