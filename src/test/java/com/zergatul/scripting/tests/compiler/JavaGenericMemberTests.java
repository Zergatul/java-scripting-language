package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.Getter;
import com.zergatul.scripting.IndexGetter;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.type.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Future;
import java.util.function.*;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaGenericMemberTests {

    @BeforeEach
    public void setup() {
        Root.strings = new StringStorage();
        Root.ints = new IntStorage();
        Root.names = new ArrayList<>();
        Root.scores = new HashMap<>();
        Root.box = new Box<>("initial");
    }

    @Test
    public void collectionReadWriteTest() {
        compile(Root.class, """
                names.add("abc");
                strings.add(names.get(0).toUpper());
                scores.put("abc", 4);
                if (scores.get("missing") == null && null != scores.get("abc")) {
                    ints.add(scores.get("abc") + 3);
                }
                """).run();
        assertEquals(List.of("ABC"), Root.strings.list);
        assertEquals(List.of(7), Root.ints.list);
    }

    @Test
    public void boxedCallbackAndUnboxingTest() {
        compile(Root.class, """
                scores.compute("count", (key, old) => old == null ? 1 : old + 1);
                scores.compute("count", (key, old) => old == null ? 1 : old + 1);
                ints.add(scores.get("count"));
                """).run();
        assertEquals(List.of(2), Root.ints.list);
        Runnable unbox = compile(Root.class, "let n: int = scores.get(\"missing\");");
        assertThrows(NullPointerException.class, unbox::run);
    }

    @Test
    public void wildcardInvocationTest() {
        compile(Root.class, """
                let value = api.source()();
                strings.add(value.toString());
                """).run();
        assertEquals(List.of("123"), Root.strings.list);
        assertEquals(BinderErrors.CallableInvalidArguments.code(),
                getDiagnostics(Root.class, "api.sink()(\"unsafe\");").getFirst().code);
    }

    @Test
    public void nestedAndInheritedMembersTest() {
        compile(Root.class, """
                strings.add(api.derived.read().get(0).toUpper());
                strings.add(api.derived.get().get(0));
                strings.add(api.map().get("a").get(0).value);
                strings.add(api.array()[0].get(0));
                strings.add(box.items()[0].toUpper());
                """).run();
        assertEquals(List.of("HELLO", "hello", "initial", "hello", "INITIAL"), Root.strings.list);
    }

    @Test
    public void fieldsTest() {
        compile(Root.class, """
                box.value += "!";
                strings.add(box.value);
                box.#hidden = "private";
                box.#hidden += "!";
                strings.add(box.#hidden);
                strings.add(box.#echo("echo").toUpper());
                """).run();
        assertEquals(List.of("initial!", "private!", "ECHO"), Root.strings.list);
    }

    @Test
    public void methodReferenceAndCallbackTest() {
        compile(Root.class, """
                let read = box.get;
                strings.add(read().toUpper());
                let echo = box.#echo;
                strings.add(echo("private"));
                strings.add(api.invoke(box.get));
                strings.add(box.apply(x => x.toUpper()));
                strings.add(api.supplier()().toUpper());
                strings.add(api.callback(list => list.get(0).toUpper()));
                """).run();
        assertEquals(List.of("INITIAL", "private", "initial", "INITIAL", "HELLO", "HELLO"), Root.strings.list);
    }

    @Test
    public void futureTest() {
        compileAsync(Root.class, """
                let items = await api.later();
                strings.add(items.get(0).toUpper());
                strings.add(await box.later());
                """).run().join();
        assertEquals(List.of("HELLO", "initial"), Root.strings.list);
    }

    @Test
    public void argumentValidationTest() {
        for (String statement : List.of("box.set(1);", "names.add(123);", "api.accept(api.numbers());",
                "api.accept(new Java::java.util.ArrayList());", "api.unknown().add(1);")) {
            var diagnostics = getDiagnostics(Root.class, statement);
            assertEquals(BinderErrors.MethodInvalidArguments.code(), diagnostics.getFirst().code, statement);
        }
    }

    @Test
    public void parameterizedSupertypeTest() {
        compile(Root.class, """
                names.add("one");
                api.accept(names);
                api.accept(api.derived.get());
                """).run();
        assertEquals(List.of("one", "hello"), Root.strings.list);
    }

    @Test
    public void specializedJavaOverrideTest() {
        compile(Root.class, """
                let put = api.sink.accept;
                put("override");
                """).run();
        assertEquals(List.of("override"), Root.strings.list);
    }

    @Test
    public void scriptOverrideRequiringBridgeTest() {
        compile(Root.class, """
                import com.zergatul.scripting.tests.compiler.JavaGenericMemberTests$Names;
                class Test : Names {
                    override get(): string = "name";
                }
                let test = new Test();
                let names: Names = test;
                strings.add(test.get());
                strings.add(names.get());
                """).run();
        assertEquals(List.of("name", "name"), Root.strings.list);
    }

    @Test
    public void constructorTest() throws Exception {
        SType type = SType.fromJavaType(Root.class.getField("box").getGenericType());
        ConstructorReference constructor = type.getConstructors().getFirst();
        assertEquals(type, constructor.getOwner());
        assertEquals(List.of(SString.instance), constructor.getParameterTypes());
    }

    @Test
    public void freeMethodVariablesTest() {
        compile(Root.class, """
                api.with(s => s.toUpper());
                api.visit(api.bounded.get(), x => strings.add(x.name));
                names.add("abc");
                names.stream().map(s => s.toUpper()).forEach(x => strings.add(x.toString()));
                """).run();
        assertEquals(List.of("TEST", "entry", "ABC"), Root.strings.list);
    }

    @Test
    public void wildcardArgumentsTest() {
        compile(Root.class, """
                names.addAll(api.derived.get());
                api.takeAny(names);
                api.takeAny(api.unknown().subList(0, 1));
                api.takeText(names);
                api.takeLower(names);
                api.takeStage(box.later());
                api.takeFuture(box.later());
                """).run();
        assertEquals(List.of("hello", "added"), Root.names);
        assertEquals(List.of(1, 1), Root.ints.list);
        assertEquals(List.of("hello", "initial", "initial"), Root.strings.list);
        for (String bad : List.of("api.takeText(api.numbers());", "api.takeLower(api.numbers());",
                "api.takeStage(api.later());", "api.takeFuture(api.later());")) {
            assertEquals(BinderErrors.MethodInvalidArguments.code(), getDiagnostics(Root.class, bad).getFirst().code, bad);
        }
    }

    @Test
    public void wildcardResultTest() {
        compile(Root.class, """
                let value = api.unknown().get(0);
                value = "changed";
                strings.add(value.toString());
                strings.add(api.nested()()());
                strings.add(api.bounded.get().name);
                ints.add(-api.upper.get(0) + api.upper.get(1));
                ints.add(api.upper.get(0));
                """).run();
        assertEquals(List.of("changed", "inner", "entry"), Root.strings.list);
        assertEquals(List.of(2, 3), Root.ints.list);
        assertEquals(BinderErrors.MethodInvalidArguments.code(), getDiagnostics(Root.class, "api.upper.add(1);").getFirst().code);
    }

    @Test
    public void boxedCompoundAssignmentTest() {
        compile(Root.class, """
                let b = api.integerBox();
                b.value += 4;
                b.#hidden = 3;
                b.#hidden += 5;
                let array = b.items();
                array[0] += 2;
                let n = scores.get("missing");
                n ??= 7;
                n += 10;
                ints.add(b.value);
                ints.add(b.#hidden);
                ints.add(array[0]);
                ints.add(n);
                ints.add(scores.get("other") ?? 11);
                """).run();
        assertEquals(List.of(5, 8, 7, 17, 11), Root.ints.list);
    }

    @Test
    public void rawOverrideTest() {
        compile(Root.class, """
                import com.zergatul.scripting.tests.compiler.JavaGenericMemberTests$Handler;
                class Test : Handler {
                    override handle(list: Java::java.util.List): string = list.get(0).toString();
                }
                strings.add(api.handle(new Test()));
                """).run();
        assertEquals(List.of("handled"), Root.strings.list);
    }

    @Test
    public void inaccessibleTypeArgumentTest() {
        compile(Root.class, """
                strings.add(api.hidden.get(0).toString());
                api.hidden.forEach(x => strings.add(x.toString()));
                """).run();
        assertEquals(List.of("hidden", "hidden"), Root.strings.list);
    }

    @Test
    public void customMemberTest() {
        compileWithCustomType(Root.class, Custom.class, """
                strings.add(custom.item.toUpper());
                strings.add(custom[0].toUpper());
                strings.add(api.custom.item.toUpper());
                strings.add(api.custom[0].toUpper());
                """).run();
        assertEquals(List.of("ONE", "ONE", "TWO", "TWO"), Root.strings.list);
    }

    @Test
    public void covariantMethodReferenceTest() {
        compile(Root.class, "strings.add(api.readObject(box.get).toString());").run();
        assertEquals(List.of("initial"), Root.strings.list);
        assertEquals(BinderErrors.MethodInvalidArguments.code(), getDiagnostics(Root.class, "api.writeObject(box.set);").getFirst().code);
    }

    public static class Root {
        public static Custom<String> custom = new Custom<>("one");
        public static StringStorage strings;
        public static IntStorage ints;
        public static Box<String> box;
        public static ArrayList<String> names;
        public static Map<String, Integer> scores;
        public static Api api = new Api();
    }

    public interface Reader<T> {
        T get();

        default T read() {
            return get();
        }
    }

    public static class Box<T> implements Reader<T> {
        public T value;
        private T hidden;

        public Box(T value) {
            this.value = value;
        }

        public T get() {
            return value;
        }

        public void set(T value) {
            this.value = value;
        }

        public T apply(UnaryOperator<T> operator) {
            return operator.apply(value);
        }

        private T echo(T input) {
            return input;
        }

        @SuppressWarnings("unchecked")
        public T[] items() {
            T[] array = (T[]) java.lang.reflect.Array.newInstance(value.getClass(), 1);
            array[0] = value;
            return array;
        }

        public CompletableFuture<T> later() {
            return CompletableFuture.completedFuture(value);
        }
    }

    public static class Derived<T> extends Box<List<T>> {
        public Derived(T x) {
            super(List.of(x));
        }
    }

    public interface Names extends Supplier<String> {}

    public static class Sink implements Consumer<String> {
        @Override
        public void accept(String value) {
            Root.strings.add(value);
        }
    }

    public interface Handler {
        String handle(List<String> list);
    }

    static class Hidden {
        public String toString() { return "hidden"; }
    }

    public static class Entry {
        public String name = "entry";
    }

    public static class SpecialEntry extends Entry implements SerializableMarker {}

    public interface SerializableMarker {}

    public static class Bounded<T extends Entry> {
        private final T value;
        public Bounded(T value) { this.value = value; }
        public T get() { return value; }
    }

    @CustomType(name = "Custom")
    public static class Custom<T> {
        private final T item;

        public Custom(T item) { this.item = item; }

        @Getter(name = "item")
        public T item() { return item; }

        @IndexGetter
        public T at(int i) { return item; }
    }

    public static class Api {
        public Bounded<? extends SerializableMarker> bounded = new Bounded<>(new SpecialEntry());
        public List<? extends Integer> upper = List.of(3, 5);
        public List<Hidden> hidden = List.of(new Hidden());
        public Custom<String> custom = new Custom<>("two");

        public <R> void with(Function<String, R> f) { Root.strings.add(f.apply("test").toString()); }
        public <T extends Entry> void visit(T item, Consumer<T> c) { c.accept(item); }
        public void takeAny(List<?> values) { Root.ints.add(values.size()); }
        public void takeText(List<? extends CharSequence> values) { Root.strings.add(values.getFirst().toString()); }
        public void takeLower(List<? super String> values) { values.add("added"); }
        public void takeStage(CompletionStage<String> stage) { Root.strings.add(stage.toCompletableFuture().join()); }
        public void takeFuture(Future<String> future) { Root.strings.add(future.resultNow()); }
        public Box<Integer> integerBox() { return new Box<>(1); }
        public Supplier<? extends Supplier<String>> nested() { return () -> () -> "inner"; }
        public String handle(Handler handler) { return handler.handle(List.of("handled")); }
        public Object readObject(Supplier<Object> read) { return read.get(); }
        public void writeObject(Consumer<Object> write) { write.accept(1); }

        public Sink sink = new Sink();
        public Derived<String> derived = new Derived<>("hello");

        public Map<String, List<Box<String>>> map() {
            return Map.of("a", List.of(Root.box));
        }

        @SuppressWarnings("unchecked")
        public List<String>[] array() {
            return new List[] { derived.get() };
        }

        public void accept(List<String> names) {
            Root.strings.add(names.getFirst());
        }

        public List<Integer> numbers() {
            return List.of(1);
        }

        public List<?> unknown() {
            return numbers();
        }

        public String invoke(Supplier<String> supplier) {
            return supplier.get();
        }

        public Supplier<? super String> source() {
            return (Supplier<Object>) () -> 123;
        }

        public Consumer<? extends CharSequence> sink() {
            return (Consumer<StringBuilder>) value -> {};
        }

        public Supplier<String> supplier() {
            return () -> "hello";
        }

        public String callback(Function<List<String>, String> callback) {
            return callback.apply(derived.get());
        }

        public CompletableFuture<List<String>> later() {
            return derived.later();
        }
    }
}