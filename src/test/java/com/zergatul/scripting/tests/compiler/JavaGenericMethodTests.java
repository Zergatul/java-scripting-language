package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.parser.ParserErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.type.CustomType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaGenericMethodTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.strings = new StringStorage();
    }

    @Test
    public void staticCallsTest() {
        compile(Root.class, """
                import java.util.*;
                type Values = List<string>;
                let names: Values = List::of<string>("a", "b");
                strings.add(Collections.max<string>(names).toUpper());
                ints.add(Java::java.util.Collections::emptyList<int>().size());
                let scores = Map::of<string, int>("a", 42);
                ints.add(scores.get("a"));
                strings.add(api.echo<Values>(names).get(0));
                """).run();
        assertEquals(List.of("B", "a"), Root.strings.list);
        assertEquals(List.of(0, 42), Root.ints.list);
    }

    @Test
    public void arrayOverloadTest() {
        compile(Root.class, """
                import java.util.List;
                let values = new string[] { "a", "b" };
                ints.add(List::of(values).size());
                ints.add(List::of<string>(values).size());
                ints.add(List::of<string[]>(values).size());
                """).run();
        assertEquals(List.of(2, 2, 1), Root.ints.list);
    }

    @Test
    public void nestedTypesAndCallbacksTest() {
        compile(Root.class, """
                import java.util.*;
                let row = List::of<string>("hello");
                let rows = api.echo<List<List<string>>>(List::of<List<string>>(row));
                strings.add(rows.get(0).get(0).toUpper());
                let mapped = row.stream().map<string>(x => x.toUpper()).toList();
                strings.add(mapped.get(0));
                let fn = api.echo<int => int>(n => n + 3);
                ints.add(fn(4));
                """).run();
        assertEquals(List.of("HELLO", "HELLO"), Root.strings.list);
        assertEquals(List.of(7), Root.ints.list);
    }

    @Test
    public void boxedAndArrayArgumentsTest() {
        compile(Root.class, """
                let n = api.echo<int>(null);
                if (n == null) { ints.add(api.echo<int>(4) + 1); }
                let a = api.echo<int[]>(new int[] { 11 });
                ints.add(a[0]);
                let result = api.array<string>(new string[] { "x" });
                strings.add(result[0].toUpper());
                """).run();
        assertEquals(List.of(5, 11), Root.ints.list);
        assertEquals(List.of("X"), Root.strings.list);
        assertThrows(NullPointerException.class, compile(Root.class, "let n: int = api.echo<int>(null);")::run);
    }

    @Test
    public void receiverAndMethodBindingsTest() {
        compile(Root.class, """
                strings.add(api.convert<string>("ok", x => x.toUpper()));
                ints.add(api.convert<int>("ok", x => 9));
                ints.add(api.shadow<int>(12));
                strings.add(api.same<string>("yes").toUpper());
                strings.add(api.#hidden<string>("private").toUpper());
                """).run();
        assertEquals(List.of("OK", "YES", "PRIVATE"), Root.strings.list);
        assertEquals(List.of(9, 12), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.same<int>(5);");
        error(BinderErrors.MethodInvalidArguments.code(), "api.convert<int>(5, x => 1);");
    }

    @Test
    public void boundsAndOverloadsTest() {
        compile(Root.class, """
                strings.add(api.pick("regular"));
                strings.add(api.pick<string>("typed"));
                strings.add(api.pick<int>(1));
                strings.add(api.pick<int, string>(1));
                ints.add(api.bounded<int>(11));
                strings.add(api.select<int>(1, "exact"));
                strings.add(api.dependent<Java::java.lang.CharSequence, string>("ok").toUpper());
                """).run();
        assertEquals(List.of("regular", "text", "number", "two", "exact", "OK"), Root.strings.list);
        assertEquals(List.of(11), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.bounded<string>(\"bad\");");
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.dependent<string, int>(1);");
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.pick<Java::java.lang.Object>(\"regular\");");
    }

    @Test
    public void projectedOverloadsTest() {
        compile(Root.class, """
                strings.add(text.merged<int>("a"));
                strings.add(text.merged<string, int>("b"));
                """).run();
        assertEquals(List.of("receiver", "method"), Root.strings.list);
        error(BinderErrors.LetOverloadedReference.code(), "let f = text.merged;");
    }

    @Test
    public void inheritedOverloadsTest() {
        compile(Root.class, """
                strings.add(derived.choose<int>("x"));
                strings.add(derived.choose<string, int>("x"));
                let f = derived.overridden;
                strings.add(f("x"));
                """).run();
        assertEquals(List.of("base", "derived", "override"), Root.strings.list);
        error(BinderErrors.TypeArgumentsNotAllowed.code(), "derived.overridden<int>(1);");
    }

    @Test
    public void customTypeBridgesTest() {
        compileWithCustomType(Root.class, Custom.class, """
                let f = custom.value;
                strings.add(f().toUpper());
                strings.add(custom.inherited());
                """).run();
        assertEquals(List.of("CUSTOM", "inherited"), Root.strings.list);
    }

    @Test
    public void wildcardReceiverTest() {
        compile(Root.class, """
                strings.add(consumer.same<string>("ok").toUpper());
                """).run();
        assertEquals(List.of("OK"), Root.strings.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), "producer.same<string>(\"bad\");");
    }

    @Test
    public void baseAndImplicitReceiverTest() {
        compile(Root.class, """
                class Child : Java::%s<string> {
                    test(): void {
                        strings.add(base.echo<string>("base").toUpper());
                        ints.add(echo<int>(3));
                    }
                }
                new Child().test();
                """.formatted(Api.class.getName())).run();
        assertEquals(List.of("BASE"), Root.strings.list);
        assertEquals(List.of(3), Root.ints.list);
    }

    @Test
    public void scriptClassAndFutureTest() {
        compileAsync(Root.class, """
                class Item { read(): int = 17; }
                let value = api.echo<Item>(new Item());
                ints.add(value.read());
                let text = await api.later<string>("ok");
                strings.add(text.toUpper());
                ints.add(api.echo<int>(await api.later<int>(6)));
                """).run().join();
        assertEquals(List.of(17, 6), Root.ints.list);
        assertEquals(List.of("OK"), Root.strings.list);
    }

    @Test
    public void invalidCallsTest() {
        error(BinderErrors.TypeArgumentsNotAllowed.code(), "api.toString<int>();");
        error(BinderErrors.TypeArgumentsNotAllowed.code(), "function f(): int = 1; f<int>();");
        error(BinderErrors.TypeArgumentsNotAllowed.code(), "let f: int => int = n => n; f<int>(1);");
        error(BinderErrors.GenericMethodArityMismatch.code(), "api.echo<int, string>(1);");
        error(BinderErrors.MethodInvalidArguments.code(), "api.echo<string>(1);");
        error(BinderErrors.NoOverloadedMethods.code(), "api.echo<string>();");
        error(BinderErrors.TypeNotDefined.code(), "api.echo<Missing>(null);");
        error(ParserErrors.TypeExpected.code(), "api.echo<>(1);");
        error(ParserErrors.TypeExpected.code(), "api.echo<int,>(1);");
        error(BinderErrors.MethodInvalidArguments.code(), "api.echo<Java::java.util.List<int>>(new Java::java.util.ArrayList());");
    }

    @Test
    public void comparisonTest() {
        compile(Root.class, """
                function both(a: boolean, b: boolean): void {
                    if (a && b) { ints.add(1); }
                }
                let a = 1;
                let b = 2;
                both(a < b, b > a);
                both(a < 2, b > (a));
                both(a < b, b > (a));
                both(a < b, b >= a);
                both(a < api.echo<int>(b), api.echo<int>(b) > a);
                """).run();
        assertEquals(List.of(1, 1, 1, 1, 1), Root.ints.list);
    }

    private void error(String expected, String script) {
        var diagnostics = getDiagnostics(Root.class, script);
        assertEquals(List.of(expected), diagnostics.stream().map(d -> d.code).toList(), script);
    }

    public static class Root {
        public static IntStorage ints;
        public static StringStorage strings;
        public static Derived derived = new Derived();
        public static Custom custom = new Custom();
        public static Api<String> api = new Api<>();
        public static Api<CharSequence> text = new Api<>();
        public static Api<? extends CharSequence> producer = text;
        public static Api<? super String> consumer = text;
    }

    public static class Base<T> {
        public <U> String choose(T value) { return "base"; }
        public <U> String overridden(U value) { return "base"; }
    }

    public static class Derived extends Base<CharSequence> {
        public <U extends CharSequence, V> String choose(U value) { return "derived"; }
        @Override public String overridden(Object value) { return "override"; }
    }

    static class HiddenBase {
        public Object value() { return "base"; }
        public String inherited() { return "inherited"; }
    }

    @CustomType(name = "Custom")
    public static class Custom extends HiddenBase {
        @Override public String value() { return "custom"; }
    }

    public static class Api<T> {
        public <U> U echo(U value) { return value; }
        public <U> U[] array(U[] values) { return values; }
        public <U> U convert(T input, Function<? super T, ? extends U> fn) { return fn.apply(input); }
        public <T> T shadow(T value) { return value; }
        public <U extends T> U same(U value) { return value; }
        public <A, B extends A> B dependent(B value) { return value; }
        public <U extends Number & Comparable<? super U>> U bounded(U number) { return number; }
        public <U> CompletableFuture<U> later(U value) { return CompletableFuture.completedFuture(value); }
        private <U> U hidden(U value) { return value; }
        public <U> String select(U key, Object value) { return "broad"; }
        public <U> String select(U key, String value) { return value; }
        public <U> String merged(T value) { return "receiver"; }
        public <U extends CharSequence, V> String merged(U value) { return "method"; }
        public String pick(String value) { return value; }
        public <A extends CharSequence> String pick(A value) { return "text"; }
        public <A extends Number> String pick(A value) { return "number"; }
        public <A, B> String pick(A value) { return "two"; }
    }
}