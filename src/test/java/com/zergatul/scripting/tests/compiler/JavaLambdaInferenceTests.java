package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.BiFunction;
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
    public void openLambdaReturnTest() {
        compile(Root.class, """
                import java.util.*;
                let names: List<string> = api.make(() => List::of());
                let other: List<string> = api.make(() => { return Collections::emptyList(); });
                let items: List<string> = api.make(() => new ArrayList<>());
                items.add("abc");
                let nested: List<string> = api.make(() => api.make(() => List::of()));
                let mapped: Optional<List<string>> = Optional::of("a").map(x => new ArrayList<>());
                mapped.get().add("xy");
                ints.add(names.size() + other.size() + nested.size());
                ints.add(items.get(0).length);
                ints.add(mapped.get().get(0).length);
                """).run();
        assertEquals(List.of(0, 3, 2), Root.ints.list);
    }

    @Test
    public void conditionalLambdaReturnTest() {
        compile(Root.class, """
                import java.util.*;
                let empty: List<string> = api.make(() => false ? List::of() : Collections::emptyList());
                let nullable: List<string> = api.make(() => true ? List::of() : null);
                let items: Collection<string> = api.make(() => {
                    if (true) { return List::of("abc"); }
                    return Set::of("xyz");
                });
                ints.add(empty.size() + nullable.size());
                ints.add(items.iterator().next().length);
                """).run();
        assertEquals(List.of(0, 3), Root.ints.list);
    }

    @Test
    public void fixedLambdaReturnDiagnosticTest() {
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let names: List<string> = api.make(() => new ArrayList());
                """);
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let names: List<string> = api.make(() => List::of<int>());
                """);
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let raw = api.make(() => List::of());
                let names: List<string> = raw;
                """);
    }

    @Test
    public void concreteReturnAndSiblingTest() {
        compile(Root.class, """
                import java.util.*;
                let values = api.make(() => {
                    if (true) { return List::of("abc"); }
                    return List::of();
                });
                ints.add(values.get(0).length);
                let result = api.both(() => List::of(), () => List::of("ab"));
                ints.add(result.get(0).length);
                let indirect: List<string> = api.identity(api.make(() => List::of()));
                ints.add(indirect.size());
                """).run();
        assertEquals(List.of(3, 2, 0), Root.ints.list);
    }

    @Test
    public void widerLambdaTargetTest() {
        compile(Root.class, """
                import java.util.*;
                import java.lang.Object;
                let value: Optional<Object> = Optional::of("abc").map(x => x);
                let values: Optional<Collection<string>> = Optional::of("ab").map(x => List::of(x));
                strings.add(value.get().toString());
                ints.add(values.get().iterator().next().length);
                """).run();
        assertEquals(List.of("abc"), Root.strings.list);
        assertEquals(List.of(2), Root.ints.list);
    }

    @Test
    public void dependentBoundTest() {
        compile(Root.class, """
                import java.util.*;
                let seed = List::of("abc");
                let a = api.supply(seed, () => List::of());
                let b = api.supply(seed, () => { return new ArrayList<>(); });
                let c = api.bound(seed, Collections::emptyList());
                let typed: List<string> = c;
                let d = api.supply(seed, false ? Collections::emptyList : (() => List::of()));
                let e: Collection<string> = api.supply(seed, () => new ArrayList<>());
                let f = api.bound(seed, new ArrayList<>());
                let concrete: ArrayList<string> = f;
                ints.add(a.size() + typed.size() + d.size() + e.size() + concrete.size());
                b.add("xy");
                ints.add(b.get(0).length);
                """).run();
        assertEquals(List.of(0, 2), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), """
                import java.util.*;
                api.supply(List::of("a"), () => List::of(1));
                """);
    }

    @Test
    public void collectionSupplierTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                let names = List::of("abc", "def");
                let items = names.stream().collect(Collectors::toCollection(() => new ArrayList<>()));
                ints.add(items.get(0).length);
                let set = names.stream().collect(Collectors::toCollection(() => new TreeSet<>()));
                strings.add(set.first().toUpper());
                let grouped = names.stream().collect(Collectors::groupingBy(x => x.length,
                    Collectors::toCollection(() => {
                        let local: int => string = n => "unrelated";
                        if (false) { return null; }
                        return new ArrayList<>();
                    })));
                strings.add(grouped.get(3).get(1).toUpper());
                """).run();
        assertEquals(List.of(3), Root.ints.list);
        assertEquals(List.of("ABC", "DEF"), Root.strings.list);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                import java.util.stream.Collectors;
                List::of("a").stream().collect(Collectors::toCollection(() => new ArrayList<int>()));
                """);
    }

    @Test
    public void narrowerSiblingTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                type Box = Java::com.zergatul.scripting.tests.compiler.JavaLambdaInferenceTests$Box;
                let pair = api.both(() => List::of(), () => new ArrayList<string>());
                let box = new Box<>(() => {
                    if (true) { return List::of(); }
                    return new ArrayList<string>();
                });
                let mixed: Java::java.lang.Object = api.make(() => {
                    if (true) { return List::of(); }
                    return 1;
                });
                let typed: List<string> = api.make(() => {
                    if (true) { return List::of(); }
                    return new ArrayList<string>();
                });
                let mapped = List::of("abc").stream().map(x => {
                    if (x.length > 1) { return List::of(x).stream().collect(Collectors::toList()); }
                    return new ArrayList<string>();
                }).toList();
                ints.add(pair.size() + box.value.size() + typed.size());
                ints.add(mapped.get(0).get(0).length);
                strings.add(mixed.toString());
                """).run();
        assertEquals(List.of(0, 3), Root.ints.list);
        assertEquals(List.of("[]"), Root.strings.list);
    }

    @Test
    public void nestedCollectorReturnsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                let names = List::of("abc");
                let map = names.stream().collect(Collectors::toMap(x => x, x => new ArrayList<>()));
                strings.add(map.keySet().iterator().next().toUpper());
                map.get("abc").add(1);
                ints.add(map.get("abc").size());
                let nested = names.stream().collect(Collectors::toMap(x => x,
                    x => List::of(x).stream().collect(Collectors::toList())));
                ints.add(nested.get("abc").get(0).length);
                let groups = names.stream().collect(Collectors::groupingBy(x => x.length,
                    Collectors::collectingAndThen(Collectors::toList(), list => list.stream().collect(Collectors::toSet()))));
                ints.add(groups.get(3).size());
                let wrapped = names.stream().collect(Collectors::toCollection(() => api.identity(new ArrayList<>())));
                ints.add(wrapped.get(0).length);
                """).run();
        assertEquals(List.of("ABC"), Root.strings.list);
        assertEquals(List.of(1, 3, 1, 3), Root.ints.list);
    }

    @Test
    public void delayedCallbackTargetTest() {
        compile(Root.class, """
                import java.util.*;
                let first: long = api.apply(api.length, () => "abc");
                let second: Java::java.lang.Number = api.apply(api.length, () => "abcd");
                let result: Collection<string> = api.chain(() => "abc", x => List::of(x),
                    (x, items) => items.get(0).length);
                if (first == 3L) { ints.add(second.intValue()); }
                ints.add(result.size());
                strings.add(api.pick(api.value()));
                """).run();
        assertEquals(List.of(4, 1), Root.ints.list);
        assertEquals(List.of("string"), Root.strings.list);
    }

    @Test
    public void wrappedFunctionTargetTest() {
        compile(Root.class, """
                import java.util.List;
                import java.lang.Object;
                let result: List<Object> = api.compose(x => List::of(x), api.identity(api.wrap(x => x)), "abc");
                strings.add(result.get(0).toString());
                """).run();
        assertEquals(List.of("abc"), Root.strings.list);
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

    public static class Box<T> {
        public final T value;
        public Box(Supplier<T> factory) { value = factory.get(); }
    }

    public static class Api {
        public int length(String input) { return input.length(); }
        public <T> T value() { return null; }
        public <T extends Number> String pick(T input) { return "number"; }
        public String pick(String input) { return "string"; }
        public <A, B> Function<A, B> wrap(Function<A, B> fn) { return fn; }
        public <A, B, C> C compose(Function<B, C> second, Function<A, B> first, A input) {
            return second.apply(first.apply(input));
        }
        public <A, B> B chain(Supplier<A> source, Function<A, B> map, BiFunction<A, B, Object> use) {
            A a = source.get();
            B b = map.apply(a);
            use.apply(a, b);
            return b;
        }
        public <T> T identity(T value) { return value; }
        public <T> T both(Supplier<T> first, Supplier<T> second) { first.get(); return second.get(); }
        public <V, U extends V> U supply(V seed, Supplier<U> factory) { return factory.get(); }
        public <V, U extends V> U bound(V seed, U value) { return value; }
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