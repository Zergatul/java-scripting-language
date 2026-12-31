package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.Getter;
import com.zergatul.scripting.IndexGetter;
import com.zergatul.scripting.IndexSetter;
import com.zergatul.scripting.Setter;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.FloatStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.type.CustomType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;

public class NullCoalescingTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.probe = new Probe();
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.floatStorage = new FloatStorage();
        ApiRoot.stringStorage = new StringStorage();
    }

    @Test
    public void basicTest() {
        String code = """
                function getStr1(): string = null;
                function getStr2(): string = "y";
                
                stringStorage.add(getStr1() ?? "x");
                stringStorage.add(getStr2() ?? "x");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("x", "y"), ApiRoot.stringStorage.list);
    }

    @Test
    public void throwTest() {
        String code = """
                type RuntimeException = Java::java.lang.RuntimeException;
                
                function getStr(): string = null;
                
                stringStorage.add(getStr() ?? throw new RuntimeException());
                """;

        Runnable program = compile(ApiRoot.class, code);
        Assertions.assertThrows(RuntimeException.class, program::run);
    }

    @Test
    public void rightAssociativityTest1() {
        String code = """
                class Animal {}
                class Dog : Animal {}
                class Cat : Animal {}
                
                let dog: Dog = null;
                let cat: Cat = null;
                let animal: Animal = new Animal();
                boolStorage.add((dog ?? cat ?? animal) is not null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(true), ApiRoot.boolStorage.list);
    }

    @Test
    public void rightAssociativityTest2() {
        String code = """
                class Animal {}
                class Dog : Animal {}
                class Cat : Animal {}
                
                let dog: Dog = null;
                let cat: Cat = new Cat();
                let animal: Animal = null;
                boolStorage.add((animal ?? dog ?? cat) is not null);
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.BinaryOperatorNotDefined,
                                new SingleLineTextRange(8, 28, 162, 10),
                                "??", "Dog", "Cat")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void augmentedAssignmentTest1() {
        String code = """
                let str: string = null;
                str ??= "none";
                stringStorage.add(str);
                str ??= "x";
                stringStorage.add(str);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("none", "none"), ApiRoot.stringStorage.list);
    }

    @Test
    public void augmentedAssignmentTest2() {
        String code = """
                let str: string = null;
                str ??= throw new Java::java.lang.RuntimeException();
                """;

        Runnable program = compile(ApiRoot.class, code);
        Assertions.assertThrows(RuntimeException.class, program::run);
    }

    @Test
    public void ordinaryFallbackTest() {
        compile(ApiRoot.class, """
                let s: string = "present";
                stringStorage.add(s ?? probe.fallback());
                s ??= probe.fallback();
                intStorage.add(probe.calls);
                s = null;
                stringStorage.add(s ?? probe.fallback());
                s ??= probe.fallback();
                stringStorage.add(s);
                """).run();

        Assertions.assertEquals(List.of(0), ApiRoot.intStorage.list);
        Assertions.assertEquals(2, ApiRoot.probe.calls);
        Assertions.assertEquals(List.of("present", "fallback", "fallback"), ApiRoot.stringStorage.list);
    }

    @Test
    public void ordinaryPropertyTest() {
        compileWithCustomType(ApiRoot.class, Slot.class, """
                probe.slot().value ??= probe.fallback();
                probe.slot().value ??= probe.fallback();
                """).run();
        Assertions.assertEquals(2, ApiRoot.probe.receivers);
        Assertions.assertEquals(2, ApiRoot.probe.slot.reads);
        Assertions.assertEquals(1, ApiRoot.probe.calls);
        Assertions.assertEquals(1, ApiRoot.probe.slot.writes);
    }

    @Test
    public void skippedAwaitTest() {
        var future = compileAsync(ApiRoot.class, """
                let s: string = "present";
                stringStorage.add(s ?? await probe.load());
                s ??= await probe.load();
                stringStorage.add(s);
                """).run();
        Assertions.assertEquals(0, ApiRoot.probe.calls);
        Assertions.assertTrue(future.isDone());
        future.join();
        Assertions.assertEquals(List.of("present", "present"), ApiRoot.stringStorage.list);
    }

    @Test
    public void awaitedLeftTest() {
        var future = compileAsync(ApiRoot.class, """
                stringStorage.add(await probe.load() ?? probe.fallback());
                stringStorage.add(await probe.load() ?? await probe.load());
                """).run();
        Assertions.assertEquals(1, ApiRoot.probe.calls);
        ApiRoot.probe.pending.complete("present");
        Assertions.assertEquals(2, ApiRoot.probe.calls);
        ApiRoot.probe.pending.complete(null);
        Assertions.assertEquals(3, ApiRoot.probe.calls);
        Assertions.assertFalse(future.isDone());
        ApiRoot.probe.pending.complete("loaded");
        future.join();
        Assertions.assertEquals(List.of("present", "loaded"), ApiRoot.stringStorage.list);
    }

    @Test
    public void awaitedConstructorFallbackTest() {
        var future = compileAsync(ApiRoot.class, """
                import java.util.*;
                let names: List<string> = null;
                names ??= new ArrayList<>(Collections::singletonList(await probe.load()));
                names ??= new ArrayList<>(List::of(await probe.load()));
                stringStorage.add(names.get(0));
                """).run();

        Assertions.assertEquals(1, ApiRoot.probe.calls);
        ApiRoot.probe.pending.complete("first");
        Assertions.assertTrue(future.isDone());
        future.join();
        Assertions.assertEquals(1, ApiRoot.probe.calls);
        Assertions.assertEquals(List.of("first"), ApiRoot.stringStorage.list);
    }

    @Test
    public void awaitedCollectionFallbackTest() {
        var future = compileAsync(ApiRoot.class, """
                import java.util.*;
                let rows: List<string>[] = null;
                let result = rows ?? [
                    List::of(probe.fallback()),
                    List::of(await probe.load()),
                    new ArrayList<>()
                ];
                result[2].add("last");
                let same = result ?? [List::of(await probe.load())];
                foreach (let row in same) {
                    stringStorage.add(row.get(0));
                }
                """).run();
        Assertions.assertEquals(2, ApiRoot.probe.calls);
        Assertions.assertFalse(future.isDone());
        ApiRoot.probe.pending.complete("loaded");
        Assertions.assertTrue(future.isDone());
        future.join();
        Assertions.assertEquals(2, ApiRoot.probe.calls);
        Assertions.assertEquals(List.of("fallback", "loaded", "last"), ApiRoot.stringStorage.list);
    }

    @Test
    public void awaitedNullComparisonInLiteralTest() {
        var future = compileAsync(ApiRoot.class, """
                import java.util.*;
                let rows: List<string>[] = [
                    await probe.load() == null ? List::of("missing") : List::of(),
                    null != await probe.load() ? List::of("present") : List::of()
                ];
                stringStorage.add(rows[0].get(0));
                stringStorage.add(rows[1].get(0));
                """).run();
        Assertions.assertEquals(1, ApiRoot.probe.calls);
        ApiRoot.probe.pending.complete(null);
        Assertions.assertEquals(2, ApiRoot.probe.calls);
        ApiRoot.probe.pending.complete("loaded");
        future.join();
        Assertions.assertEquals(List.of("missing", "present"), ApiRoot.stringStorage.list);
    }

    @Test
    public void awaitedThrowFallbackTest() {
        var future = compileAsync(ApiRoot.class, """
                import java.lang.RuntimeException;
                let s: string = "present";
                s ??= throw new RuntimeException(await probe.load());
                intStorage.add(probe.calls);
                try {
                    s = null;
                    stringStorage.add(s ?? throw new RuntimeException(await probe.load()));
                } catch (e) {
                    stringStorage.add(e.getMessage());
                }
                """).run();

        Assertions.assertEquals(List.of(0), ApiRoot.intStorage.list);
        ApiRoot.probe.pending.complete("failure");
        future.join();
        Assertions.assertEquals(List.of("failure"), ApiRoot.stringStorage.list);
    }

    @Test
    public void awaitedPropertyTest() {
        var future = compileAsyncWithCustomTypes(ApiRoot.class, """
                probe.slot().value ??= await probe.load();
                probe.slot().value ??= await probe.load();
                """, Slot.class).run();
        Slot slot = ApiRoot.probe.slot;
        Assertions.assertEquals(1, ApiRoot.probe.receivers);
        Assertions.assertEquals(1, slot.reads);
        Assertions.assertEquals(0, slot.writes);
        ApiRoot.probe.pending.complete("loaded");
        Assertions.assertTrue(future.isDone());
        future.join();
        Assertions.assertEquals(2, ApiRoot.probe.receivers);
        Assertions.assertEquals(2, slot.reads);
        Assertions.assertEquals(1, slot.writes);
        Assertions.assertEquals(1, ApiRoot.probe.calls);
        Assertions.assertEquals("loaded", slot.value);
    }

    @Test
    public void nullIndexTest() {
        compileWithCustomType(ApiRoot.class, Slot.class, """
                let slot = probe.slot();
                slot[null] ??= "first";
                slot[(null)] ??= probe.fallback();
                """).run();
        Assertions.assertEquals("first", ApiRoot.probe.slot.value);
        Assertions.assertEquals(2, ApiRoot.probe.slot.reads);
        Assertions.assertEquals(1, ApiRoot.probe.slot.writes);
        Assertions.assertEquals(0, ApiRoot.probe.calls);
    }

    @Test
    public void nullIndexExpressionTest() {
        compileWithCustomType(ApiRoot.class, Slot.class, """
                probe.slot()[probe.index() == 0 ? null : null] ??= "first";
                """).run();
        Assertions.assertEquals(1, ApiRoot.probe.indices);
        Assertions.assertEquals("first", ApiRoot.probe.slot.value);
    }

    @Test
    public void awaitedNullIndexTest() {
        var future = compileAsyncWithCustomTypes(ApiRoot.class, """
                probe.slot()[await probe.load() == "key" ? null : null] ??= "first";
                """, Slot.class).run();
        Assertions.assertEquals(0, ApiRoot.probe.slot.reads);
        ApiRoot.probe.pending.complete("key");
        future.join();
        Assertions.assertEquals(1, ApiRoot.probe.slot.reads);
        Assertions.assertEquals(1, ApiRoot.probe.slot.writes);
        Assertions.assertEquals("first", ApiRoot.probe.slot.value);
    }

    @Test
    public void awaitedIndexTest() {
        var future = compileAsync(ApiRoot.class, """
                probe.items[probe.index()] ??= await probe.load();
                """).run();
        String[] original = ApiRoot.probe.items;
        Assertions.assertEquals(1, ApiRoot.probe.indices);
        ApiRoot.probe.items = new String[1];
        ApiRoot.probe.pending.complete("loaded");
        future.join();
        Assertions.assertEquals(1, ApiRoot.probe.indices);
        Assertions.assertEquals("loaded", original[0]);
        Assertions.assertNull(ApiRoot.probe.items[0]);
    }

    public static class Probe {
        public int calls;
        public int receivers;
        public int indices;
        public String[] items = new String[1];
        private final Slot slot = new Slot();
        private CompletableFuture<String> pending;

        public String fallback() { calls++; return "fallback"; }
        public CompletableFuture<String> load() { calls++; return pending = new CompletableFuture<>(); }
        public Slot slot() { receivers++; return slot; }
        public int index() { indices++; return 0; }
    }

    @CustomType(name = "Slot")
    public static class Slot {
        private String value;
        private int reads;
        private int writes;

        @IndexGetter
        public String at(String key) {
            Assertions.assertNull(key);
            return get();
        }

        @IndexSetter
        public void put(String key, String value) {
            Assertions.assertNull(key);
            set(value);
        }

        @Getter(name = "value") public String get() { reads++; return value; }
        @Setter(name = "value") public void set(String value) { writes++; this.value = value; }
    }

    public static class ApiRoot {
        public static Probe probe;
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static FloatStorage floatStorage;
        public static StringStorage stringStorage;
    }
}