package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.parser.ParserErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaGenericTypeTests {

    @BeforeEach
    public void setup() {
        Root.strings = new StringStorage();
        Root.ints = new IntStorage();
        Root.numbers = new ArrayList<>();
    }

    @Test
    public void nestedArgumentsAndConstructorsTest() {
        compile(Root.class, """
                import java.util.*;
                type Groups = Map<string, List<Item>>;
                type Item = int;
                function first(groups: Groups): Item = groups.get("key").get(0);
                let groups: Groups = new Java::java.util.HashMap<string, List<int>>();
                let items: List<int>=new ArrayList<int>();
                items.add(42);
                groups.put("key", new ArrayList<int>(items));
                ints.add(first(groups));
                """).run();
        assertEquals(List.of(42), Root.ints.list);
    }

    @Test
    public void primitiveArgumentsStayBoxedTest() {
        compile(Root.class, """
                import java.util.List;
                import java.util.HashMap;
                let map = new HashMap<string, int>();
                let items: List<int> = numbers;
                items.add(map.get("absent"));
                map.put("key", 3);
                if (items.get(0) == null) {
                    items.add(map.get("key") + 1);
                }
                """).run();
        assertEquals(Arrays.asList(null, 4), Root.numbers);
        assertThrows(NullPointerException.class, compile(Root.class, """
                let map = new Java::java.util.HashMap<string, int>();
                let value: int = map.get("absent");
                """)::run);
    }

    @Test
    public void parameterizedBaseAndRawAliasTest() {
        compile(Root.class, """
                import java.util.*;
                type CollectionClass = ArrayList;
                class Names : CollectionClass<string> {}
                let names: List<string> = new Names();
                names.add("abc");
                strings.add(names.get(0).toUpper());
                let raw: List = names;
                let typed = #cast(raw, List<string>);
                strings.add(typed.get(0));
                """).run();
        assertEquals(List.of("ABC", "abc"), Root.strings.list);
    }

    @Test
    public void scriptClassAndFunctionTest() {
        compile(Root.class, """
                import java.util.*;
                class Item { read(): int = 4; }
                let items = new ArrayList<Item>();
                items.add(new Item());
                let callbacks = new ArrayList<int => int>();
                callbacks.add(x => x * 2);
                ints.add(callbacks.get(0)(items.get(0).read()));
                """).run();
        assertEquals(List.of(8), Root.ints.list);
    }

    @Test
    public void arrayArgumentsTest() {
        compile(Root.class, """
                import java.util.*;
                let rows = new ArrayList<int[]>();
                rows.add(new int[] { 1, 2 });
                ints.add(rows.get(0)[1]);
                let arrays: List<string>[] = null;
                """).run();
        assertEquals(List.of(2), Root.ints.list);
    }

    @Test
    public void functionalInterfaceTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.function.Function;
                type Count = List<string>=>int;
                let count: Count = values => values.size();
                let callback: Function<List<string>, int> = values => count(values);
                ints.add(callback(new ArrayList<string>()));
                """).run();
        assertEquals(List.of(0), Root.ints.list);
    }

    @Test
    public void customTypeTest() {
        compileWithCustomType(Root.class, JavaGenericMemberTests.Custom.class, """
                let box: Custom<string> = new Custom<string>("abc");
                strings.add(box.item.toUpper());
                """).run();
        assertEquals(List.of("ABC"), Root.strings.list);
    }

    @Test
    public void futureTest() {
        compileAsync(Root.class, """
                import java.util.concurrent.CompletableFuture;
                let future = new CompletableFuture<string>();
                future.complete("ok");
                strings.add(await future);
                """).run().join();
        assertEquals(List.of("ok"), Root.strings.list);
    }

    @Test
    public void invalidConversionsTest() {
        for (String expression : List.of("new ArrayList()", "new ArrayList<int>()", "new ArrayList<Java::java.lang.Object>()")) {
            assertEquals(BinderErrors.CannotImplicitlyConvert.code(),
                    error("let names: List<string> = " + expression + ";"));
        }
        assertEquals(BinderErrors.MethodInvalidArguments.code(), error("new ArrayList<string>().add(1);"));
        assertEquals(BinderErrors.ConstructorInvalidArguments.code(), error("new ArrayList<string>(numbers);"));
    }

    @Test
    public void coalescingAssignmentRejectsUncheckedConversionsTest() {
        for (String code : List.of(
                "let raw: List = new ArrayList(); let names: List<string> = null; names ??= raw;",
                "let names: ArrayList<string> = null; names ??= new ArrayList();",
                "let names: List<string> = null; names ??= new ArrayList<int>();",
                "let groups: List<List<string>> = null; groups ??= new ArrayList<List>();",
                "let raw: List = new ArrayList(); let rows: List<string>[] = null; rows[0] ??= raw;",
                "class Data { names: List<string>; } let raw: List = new ArrayList(); new Data().names ??= raw;",
                "let names: List<string> = null; let raw: List = new ArrayList(); names ??= names ?? raw;",
                "let names: List<string> = null; names ??= new Java::java.lang.Object();")) {
            var diagnostics = getDiagnostics(Root.class, "import java.util.*; " + code);
            assertEquals(List.of(BinderErrors.CannotImplicitlyConvert.code()),
                    diagnostics.stream().map(d -> d.code).toList(), code);
        }
    }

    @Test
    public void coalescingAssignmentTargetTest() {
        compile(Root.class, """
                import java.util.*;
                class Data { names: List<string>; }
                let names: List<string> = null;
                names ??= new ArrayList<>();
                names.add("first");
                names ??= throw new Java::java.lang.RuntimeException();
                strings.add(names.get(0));
                let empty: List = new ArrayList();
                let raw: List = names ?? empty;
                let copy: List<string> = null;
                copy ??= #cast(raw, List<string>);
                strings.add(copy.get(0));
                let data = new Data();
                data.names ??= new ArrayList<>(names);
                strings.add(data.names.get(0));
                let items: List<int> = null;
                items ??= Collections::emptyList();
                ints.add(items.size());
                """).run();
        assertEquals(List.of("first", "first", "first"), Root.strings.list);
        assertEquals(List.of(0), Root.ints.list);
    }

    @Test
    public void coalescingAssignmentCallbackTest() {
        compile(Root.class, """
                import java.util.function.*;
                let increment: Function<int, int> = null;
                increment ??= x => x + 1;
                let count: Supplier<int> = null;
                count ??= numbers.size;
                numbers.add(42);
                ints.add(increment(count()));
                """).run();
        assertEquals(List.of(2), Root.ints.list);
    }

    @Test
    public void coalescingAssignmentConditionalTest() {
        compile(Root.class, """
                import java.util.*;
                function create(flag: boolean): List<string> {
                    let names: List<string> = null;
                    names ??= flag ? new ArrayList<string>(List::of("one")) : new LinkedList<string>(List::of("two"));
                    return names;
                }
                strings.add(create(true).get(0).toUpper());
                strings.add(create(false).get(0).toUpper());
                """).run();
        assertEquals(List.of("ONE", "TWO"), Root.strings.list);
    }

    @Test
    public void invalidArgumentsTest() {
        assertEquals(BinderErrors.GenericArityMismatch.code(), error("type M = Map<string>;"));
        assertEquals(BinderErrors.GenericArityMismatch.code(), error("type L = List<string, int>;"));
        assertEquals(BinderErrors.NotGenericType.code(), error("type V = int<string>;"));
        assertEquals(BinderErrors.NotGenericType.code(), error("type V = Date<int>;"));
        assertEquals(BinderErrors.NotGenericType.code(), error("type A = List<int>; type B = A<string>;"));
        assertEquals(BinderErrors.TypeAliasLoop.code(), error("type A = List<B>; type B = Map<string, A>;"));
        assertEquals(ParserErrors.TypeExpected.code(), error("type L = List<>;"));
        assertEquals(ParserErrors.TypeExpected.code(), error("type M = Map<string, >;"));
    }

    @Test
    public void recursiveBoundTest() {
        assertEquals(BinderErrors.InvalidTypeArgumentBound.code(), error("type Bad = EnumSet<string>;"));
        compile(Root.class, """
                import java.util.EnumSet;
                import java.time.DayOfWeek;
                let days: EnumSet<DayOfWeek> = null;
                """).run();
    }

    @Test
    public void erasedRuntimeTypesTest() {
        for (String expression : List.of("numbers is L", "numbers is List<int> items", "numbers as List<int>")) {
            assertEquals(BinderErrors.ErasedTypeCheck.code(), error("type L = List<int>; let result = " + expression + ";"));
        }
        assertEquals(BinderErrors.GenericArrayCreation.code(), error("let a = new List<int>[2];"));
        assertEquals(BinderErrors.GenericArrayCreation.code(), error("let a = new List<int>[] { numbers };"));
    }

    @Test
    public void erasedSignaturesTest() {
        assertEquals(BinderErrors.FunctionAlreadyDeclared.code(), error("""
                function use(x: List<int>): void {}
                function use(x: List<string>): void {}
                """));
        assertEquals(BinderErrors.MethodAlreadyDeclared.code(), error("""
                class C { use(x: List<int>[]): void {} use(x: List[]): void {} }
                """));
        assertEquals(BinderErrors.ConstructorAlreadyDeclared.code(), error("""
                class C { constructor(x: List<int>) {} constructor(x: List<string>) {} }
                """));
        assertEquals(BinderErrors.DuplicateInterface.code(), error("""
                class C : Java::java.util.function.Supplier<string>, Java::java.util.function.Supplier<int> {}
                """));
        assertEquals(BinderErrors.GenericOverrideRequiresBridge.code(), error("""
                class C : Java::java.util.function.Supplier<C> { get(): C = this; }
                """));
    }

    @Test
    public void inheritedInterfaceArgumentsTest() {
        assertEquals(BinderErrors.ConflictingInterfaceArguments.code(), error("""
                class Names : ArrayList<string> {}
                class Invalid : Names, Collection<int> {}
                """));
        assertEquals(BinderErrors.ConflictingInterfaceArguments.code(), error("""
                class Invalid : ArrayList, List<int> {}
                """));
        compile(Root.class, """
                import java.util.*;
                class Names : ArrayList<string>, List<string> {}
                let names = new Names();
                names.add("abc");
                strings.add(names.get(0));
                """).run();
        assertEquals(List.of("abc"), Root.strings.list);
    }

    @Test
    public void javaViewsOfTypeArgumentsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.lang.Integer;
                import java.lang.String;
                let values: List<Integer> = numbers;
                let nested: Map<String, List<Integer>> = new HashMap<string, List<int>>();
                nested.put("x", values);
                numbers.add(7);
                ints.add(nested.get("x").get(0).intValue());
                """).run();
        assertEquals(List.of(7), Root.ints.list);
    }

    @Test
    public void comparisonAfterCastTest() {
        compile(Root.class, """
                let n = 2;
                if (n as int < 3 && n >= 2) {
                    ints.add(n);
                }
                """).run();
        assertEquals(List.of(2), Root.ints.list);
    }

    @Test
    public void comparisonsAcrossCommasTest() {
        compile(Root.class, """
                type I = int;
                function both(a: boolean, b: boolean): void {
                    if (a && b) { ints.add(1); }
                }
                let n = 2;
                let lim = 3;
                both(n as int < 3, n > 1);
                both(n as int < lim, lim >= n);
                both(n as I < lim, lim > n);
                both(n as I < lim, lim >= n);
                let flags: boolean[] = [n as I < 3, n > 1];
                both(flags[0], flags[1]);
                """).run();
        assertEquals(List.of(1, 1, 1, 1, 1), Root.ints.list);
    }

    @Test
    public void inheritedMethodErasureTest() {
        for (String declaration : List.of(
                "class A { f(x: List<int>): void {} } class B : A { f(x: List<string>): void {} }",
                "class A { virtual f(x: List<int>[]): void {} } class B : A { virtual f(x: List<string>[]): void {} }",
                "class C : ArrayList<string> { sort(c: Comparator<int>): void {} }",
                "class C : ArrayList<string> { addAll(c: Collection<int>): boolean = false; }",
                "class C : ArrayList<string> { add(x: Java::java.lang.Object): boolean = false; }")) {
            assertEquals(BinderErrors.InheritedMethodErasureClash.code(), error(declaration), declaration);
        }
        compile(Root.class, """
                import java.util.*;
                class A { private f(x: List<int>): void {} }
                class B : A { f(x: List<string>): void {} }
                new B().f(new ArrayList<string>());
                """).run();
    }

    @Test
    public void extensionAndOperatorErasureTest() {
        for (String separator : List.of(" ", " } extension(int) { ")) {
            assertEquals(BinderErrors.ExtensionMethodAlreadyDeclared.code(), error(
                    "extension(int) { f(x: List<int>): int = 1;" + separator + "f(x: List<string>): int = 2; }"));
        }
        for (String receiver : List.of("int", "C")) {
            String declaration = receiver.equals("int") ? "extension(int)" : "class C";
            assertEquals(BinderErrors.BinaryOperationAlreadyDeclared.code(), error(declaration + """
                     {
                        operator [+] (a: %1$s, b: List<int>): int { return 1; }
                        operator [+] (a: %1$s, b: List<string>): int { return 2; }
                    }
                    """.formatted(receiver)));
        }
    }

    @Test
    public void scriptFutureTypeArgumentsTest() {
        compileAsync(Root.class, """
                import java.util.ArrayList;
                import java.util.concurrent.CompletableFuture;
                import java.lang.Void;
                async function value(): int { return 5; }
                async function done(): void {}
                let c: CompletableFuture<int> = value();
                let v: CompletableFuture<Void> = done();
                let futures = new ArrayList<CompletableFuture<int>>();
                futures.add(value());
                ints.add(await c);
                ints.add(await futures.get(0));
                await v;
                """).run().join();
        assertEquals(List.of(5, 5), Root.ints.list);
        assertEquals(BinderErrors.CannotImplicitlyConvert.code(), error("""
                async function value(): int { return 5; }
                let c: Java::java.util.concurrent.CompletableFuture<string> = value();
                """));
    }

    @Test
    public void scriptArrayArgumentTest() {
        compile(Root.class, """
                import java.util.*;
                class Item { read(): int = 4; }
                let rows = new ArrayList<Item[]>();
                rows.add(new Item[] { new Item() });
                ints.add(rows.get(0)[0].read());
                """).run();
        assertEquals(List.of(4), Root.ints.list);
    }

    @Test
    public void dependentAndIntersectionBoundsTest() {
        String name = "Java::" + Bounded.class.getName();
        assertEquals(BinderErrors.InvalidTypeArgumentBound.code(), error("type A = " + name + "<string, string>;"));
        assertEquals(BinderErrors.InvalidTypeArgumentBound.code(), error("type A = " + name + "<int, long>;"));
        compile(Root.class, "type A = " + name + "<int, int>;").run();
        assertEquals(BinderErrors.GenericOwnerRequired.code(), error("type A = Java::" + Bounded.Inner.class.getName() + "<int>;"));
    }

    public static class Bounded<T extends Number & Comparable<T>, U extends T> {
        public class Inner<V> {}
    }

    private String error(String code) {
        var diagnostics = getDiagnostics(Root.class, "import java.util.*; " + code);
        assertFalse(diagnostics.isEmpty(), code);
        return diagnostics.getFirst().code;
    }

    public static class Root {
        public static IntStorage ints;
        public static StringStorage strings;
        public static List<Integer> numbers;
    }
}