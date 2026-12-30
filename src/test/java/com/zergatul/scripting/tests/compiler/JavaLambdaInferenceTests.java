package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaLambdaInferenceTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.strings = new StringStorage();
    }

    @Test
    public void streamMapTest() {
        compile(Root.class, """
                import java.util.*;
                let names = List::of("Ada", "Grace");
                let upper: List<string> = names.stream().map(x => x.toUpper()).toList();
                strings.add(upper.get(1));
                let sizes: List<int> = names.stream().map(x => x.length).map(n => n + 1).toList();
                ints.add(sizes.get(0));
                strings.add(Optional::of("abc").map(x => x.toUpper()).get().toLower());
                """).run();
        assertEquals(List.of("GRACE", "abc"), Root.strings.list);
        assertEquals(List.of(4), Root.ints.list);
    }

    @Test
    public void nestedResultTest() {
        compile(Root.class, """
                import java.util.*;
                let words = List::of("cat", "dog");
                let items = words.stream().flatMap(s => List::of(s, s.toUpper()).stream()).toList();
                strings.add(items.get(3).toLower());
                let nested = words.stream().map(x => Map::of(x, x.length)).toList();
                ints.add(nested.get(0).get("cat") + 1);
                strings.add(api.unpack(() => List::of("ok")).toUpper());
                strings.add(api.array(() => new string[] { "yes" }).toUpper());
                """).run();
        assertEquals(List.of("dog", "OK", "YES"), Root.strings.list);
        assertEquals(List.of(4), Root.ints.list);
    }

    @Test
    public void blockAndCapturesTest() {
        compile(Root.class, """
                import java.util.*;
                let offset = 2;
                let calls = 0;
                let result: List<int> = List::of("x", "abc").stream().map(x => {
                    calls++;
                    if (x.length == 1) { return null; }
                    let value = x.length + offset;
                    return value;
                }).toList();
                if (result.get(0) == null) { ints.add(result.get(1)); }
                ints.add(calls);
                """).run();
        assertEquals(List.of(5, 2), Root.ints.list);
    }

    @Test
    public void nestedLambdaTest() {
        compile(Root.class, """
                import java.util.*;
                let prefix = "a";
                let result = List::of("b").stream().map(x => {
                    let inside = Optional::of("c").map(y => prefix + x + y).get();
                    return inside.toUpper();
                }).toList();
                strings.add(result.get(0).toLower());
                let size = api.make(() => {
                    let f: int => string = n => { return "word"; };
                    return f(1).length;
                });
                ints.add(size + 1);
                """).run();
        assertEquals(List.of("abc"), Root.strings.list);
        assertEquals(List.of(5), Root.ints.list);
    }

    @Test
    public void dependentInputsTest() {
        compile(Root.class, """
                strings.add(api.apply(x => x.toUpper(), () => "ok").toLower());
                ints.add(api.apply(x => x.length, () => "word") + 1);
                strings.add(api.inherited(x => x.toUpper()).toLower());
                strings.add(api.map("test", x => x.toUpper()).toLower());
                """).run();
        assertEquals(List.of("ok", "ab", "test"), Root.strings.list);
        assertEquals(List.of(5), Root.ints.list);
    }

    @Test
    public void scriptTypeAndFutureTest() {
        compileAsync(Root.class, """
                import java.util.concurrent.CompletableFuture;
                class Item { read(): int = 23; }
                let item = api.make(() => new Item());
                ints.add(item.read());
                let value = await CompletableFuture::supplyAsync(() => "sample");
                strings.add(value.toUpper());
                """).run().join();
        assertEquals(List.of(23), Root.ints.list);
        assertEquals(List.of("SAMPLE"), Root.strings.list);
    }

    @Test
    public void boundsAndExplicitArgumentsTest() {
        compile(Root.class, """
                ints.add(api.bounded(() => 4) + 1);
                let wide: Java::java.lang.Object = api.make<Java::java.lang.Object>(() => "ok");
                strings.add(wide.toString());
                """).run();
        assertEquals(List.of(5), Root.ints.list);
        assertEquals(List.of("ok"), Root.strings.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.bounded(() => \"oops\");");
        error(BinderErrors.CannotImplicitlyConvert.code(), "api.make<int>(() => \"oops\");");
        error(BinderErrors.NameDoesNotExist.code(), "api.make(() => missing);");
    }

    @Test
    public void overloadedTest() {
        compile(Root.class, """
                strings.add(api.select(x => x.toUpper()).toLower());
                ints.add(api.select(x => x * 2) + 1);
                """).run();
        assertEquals(List.of("abc"), Root.strings.list);
        assertEquals(List.of(5), Root.ints.list);
    }

    @Test
    public void fixedArgumentConversionsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Stream;
                let value: long = Objects::requireNonNullElseGet(5L, () => 0);
                strings.add(api.resultClass(5L, () => 0));
                Stream::iterate(1.0, x => 2).limit(2).forEach(x => api.acceptDouble(x));
                let size: long = List::of("a", "bb").stream().reduce(0L, (a, x) => x.length, (a, b) => a + b);
                if (size == 2L && value == 5L) { ints.add(3); }
                """).run();
        assertEquals(List.of("Long"), Root.strings.list);
        assertEquals(List.of(1, 2, 3), Root.ints.list);
        error(BinderErrors.CannotImplicitlyConvert.code(), "api.iterate(1, x => x * 1.5);");
    }

    @Test
    public void nestedOverloadTest() {
        compile(Root.class, """
                import java.util.Optional;
                strings.add(api.select(x => Optional::of(1).map(y => x.toUpper()).get()));
                ints.add(api.select(x => { api.run(() => { x.toUpper(); }); return 1; }));
                strings.add(api.select(x => api.make<string>(() => x.toUpper())));
                strings.add(api.mix(x => x.toUpper()));
                ints.add(api.mix(x => x * 2));
                """).run();
        assertEquals(List.of("ABC", "ABC", "ABC"), Root.strings.list);
        assertEquals(List.of(1, 4), Root.ints.list);
    }

    @Test
    public void wildcardReturnDiagnosticTest() {
        var diagnostics = getDiagnostics(Root.class, "api.unpack(() => api.wild());");
        assertEquals(1, diagnostics.size());
        assertEquals(BinderErrors.CannotImplicitlyConvert.code(), diagnostics.getFirst().code);
        assertTrue(diagnostics.getFirst().message.contains("capture of ?"));
    }

    @Test
    public void valueAndActionOverloadTest() {
        compile(Root.class, """
                strings.add(api.submit(() => "ok"));
                strings.add(api.submit(() => ints.add(1)));
                """).run();
        assertEquals(List.of("ok", "action"), Root.strings.list);
        assertEquals(List.of(1), Root.ints.list);
    }

    private void error(String expected, String script) {
        var diagnostics = getDiagnostics(Root.class, script);
        assertEquals(List.of(expected), diagnostics.stream().map(d -> d.code).toList(), script);
    }

    public static class Root {
        public static IntStorage ints;
        public static StringStorage strings;
        public static Api api = new Api();
    }

    public interface Mapper<R> extends Function<String, R> {}
    public interface IntMapper<R> { R call(Integer n); }

    public static class Api {
        public <T> String resultClass(T seed, Supplier<T> fn) { return fn.get().getClass().getSimpleName(); }
        public <T> T iterate(T seed, UnaryOperator<T> fn) { return fn.apply(seed); }
        public void acceptDouble(double value) { Root.ints.add((int) value); }
        public List<?> wild() { return List.of("a"); }
        public void run(Runnable action) { action.run(); }
        public <R> R mix(Mapper<R> fn) { return fn.apply("abc"); }
        public int mix(IntUnaryOperator fn) { return fn.applyAsInt(2); }
        public <R> String submit(Supplier<R> fn) { return fn.get().toString(); }
        public String submit(Runnable action) { action.run(); return "action"; }
        public <R> R make(Supplier<R> supplier) { return supplier.get(); }
        public <R> R unpack(Supplier<List<R>> supplier) { return supplier.get().getFirst(); }
        public <R> R array(Supplier<R[]> supplier) { return supplier.get()[0]; }
        public <A, R> R apply(Function<A, R> fn, Supplier<A> supplier) { return fn.apply(supplier.get()); }
        public <A, R> R map(A input, Function<? super A, ? extends R> fn) { return fn.apply(input); }
        public <R> R inherited(Mapper<R> fn) { return fn.apply("ab"); }
        public <R extends Number & Comparable<R>> R bounded(Supplier<R> supplier) { return supplier.get(); }
        public <R> R select(Mapper<R> fn) { return fn.apply("abc"); }
        public <R> R select(IntMapper<R> fn) { return fn.call(2); }
    }
}