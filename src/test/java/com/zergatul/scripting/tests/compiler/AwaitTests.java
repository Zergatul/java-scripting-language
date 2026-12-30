package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.AsyncRunnable;
import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.*;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compileAsync;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class AwaitTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.futures = new FutureHelper();
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.longStorage = new Int64Storage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.run = new Run();
    }

    @Test
    public void awaitOutOfAsyncContextTest() {
        String code = """
                await futures.create();
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.AwaitInNonAsyncContext, new SingleLineTextRange(1, 1, 0, 5))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void noAwaitTest() {
        String code = """
                intStorage.add(123);
                intStorage.add(456);
                intStorage.add(789);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123, 456, 789));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void simpleTest() {
        String code = """
                intStorage.add(123);
                await futures.create();
                intStorage.add(321);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123, 321));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void captureVariableTest() {
        String code = """
                let x: int = 1;
                intStorage.add(x);
                await futures.create();
                x++;
                intStorage.add(x);
                await futures.create();
                x++;
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2, 3));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void lambdaCapture1Test() {
        String code = """
                let x: int = 1;
                await futures.create();
                intStorage.add(x);
                run.once(() => x++);
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void lambdaCapture2Test() {
        String code = """
                let x: int = 1;
                intStorage.add(x);
                run.once(() => x++);
                intStorage.add(x);
                await futures.create();
                x++;
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2, 3));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void lambdaCapture3Test() {
        String code = """
                let x: int = 1;
                intStorage.add(x);
                let y: int = 4;
                run.once(() => x += y);
                intStorage.add(x);
                await futures.create();
                x++;
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 5));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 5, 6));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void lambdaCapture4Test() {
        String code = """
                let x: int = 1;
                intStorage.add(x);
                
                await futures.create();
                
                let y: int = 2;
                run.multiple(2, () => {
                    run.multiple(3, () => {
                        run.multiple(4, () => {
                            x += y;
                        });
                    });
                });
                intStorage.add(x);
                
                await futures.create();
                
                x++;
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 49));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 49, 50));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if01Test() {
        String code = """
                if (true) {
                    let x: int = 10;
                    intStorage.add(x);
                    await futures.create();
                    intStorage.add(x + 1);
                } else {
                    let x: int = 20;
                    intStorage.add(x);
                    await futures.create();
                    intStorage.add(x + 1);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 11));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if02Test() {
        String code = """
                if (false) {
                    let x: int = 10;
                    intStorage.add(x);
                    await futures.create();
                    intStorage.add(x + 1);
                } else {
                    let x: int = 20;
                    intStorage.add(x);
                    await futures.create();
                    intStorage.add(x + 1);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(20));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(20, 21));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if03Test() {
        String code = """
                if (true) {
                    let x: int = 10;
                    await futures.create();
                    intStorage.add(x + 1);
                    await futures.create();
                    intStorage.add(x + 2);
                    await futures.create();
                    intStorage.add(x + 3);
                } else {
                    let x: int = 20;
                    await futures.create();
                    intStorage.add(x + 1);
                    await futures.create();
                    intStorage.add(x + 2);
                    await futures.create();
                    intStorage.add(x + 3);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 12));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(2).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 12, 13));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if04Test() {
        String code = """
                if (false) {
                    let x: int = 10;
                    await futures.create();
                    intStorage.add(x + 1);
                    await futures.create();
                    intStorage.add(x + 2);
                    await futures.create();
                    intStorage.add(x + 3);
                } else {
                    let x: int = 20;
                    await futures.create();
                    intStorage.add(x + 1);
                    await futures.create();
                    intStorage.add(x + 2);
                    await futures.create();
                    intStorage.add(x + 3);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(21));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(21, 22));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(2).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(21, 22, 23));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if05Test() {
        String code = """
                if (true) {
                    let x: int = 10;
                    await futures.create();
                    intStorage.add(x);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if06Test() {
        String code = """
                if (false) {
                    let x: int = 10;
                    await futures.create();
                    intStorage.add(x);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertEquals(ApiRoot.futures.getVoidCount(), 0);
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if07Test() {
        String code = """
                if (true) {
                    let x: int = 10;
                    await futures.create();
                    intStorage.add(x);
                } else {
                    intStorage.add(100);
                }
                await futures.create();
                intStorage.add(200);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 200));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if08Test() {
        String code = """
                if (false) {
                    let x: int = 10;
                    await futures.create();
                    intStorage.add(x);
                } else {
                    intStorage.add(100);
                }
                await futures.create();
                intStorage.add(200);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(100));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(100, 200));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if09Test() {
        String code = """
                if (await futures.createBool()) {
                    intStorage.add(1);
                } else {
                    intStorage.add(2);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(true);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if10Test() {
        String code = """
                if (await futures.createBool()) {
                    intStorage.add(1);
                } else {
                    intStorage.add(2);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(false);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if11Test() {
        String code = """
                if (await futures.createBool()) {
                    intStorage.add(await futures.createInt());
                } else {
                    intStorage.add(2);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(true);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void if12Test() {
        String code = """
                if (await futures.createBool()) {
                    intStorage.add(await futures.createInt());
                } else {
                    intStorage.add(2);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(false);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void intFuture1Test() {
        String code = """
                let x: int = await futures.createInt();
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(100);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(100));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void intFuture2Test() {
        String code = """
                let a1: int = await futures.createInt();
                let a2: int = await futures.createInt();
                intStorage.add(a1 + a2);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(30));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void unaryExpression1Test() {
        String code = """
                let x: int = -await futures.createInt();
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(-10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void unaryExpression2Test() {
        String code = """
                let b: boolean = !await futures.createBool() && !await futures.createBool();
                intStorage.add(b ? 1 : 2);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(false);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(1).complete(false);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void binaryExpression1Test() {
        String code = """
                let x: int = await futures.createInt() + await futures.createInt();
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(30));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void binaryExpression2Test() {
        String code = """
                let x: int = await futures.createInt() + 20;
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(30));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void binaryExpression3Test() {
        String code = """
                let x: int = 10 + await futures.createInt();
                intStorage.add(x);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(30));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void constructorArgumentOrderTest() {
        var future = compileAsync(ApiRoot.class, """
                function mark(i: int): int {
                    intStorage.add(i);
                    return i;
                }
                class Item {
                    constructor(s: string, a: int, b: int, c: int, d: int, e: int) {
                        intStorage.add(a + b + c + d + e);
                    }
                }
                new Item(null, mark(1), await futures.createInt(), mark(3), await futures.createInt(), mark(5));
                """).run();

        Assertions.assertEquals(List.of(1), ApiRoot.intStorage.list);
        ApiRoot.futures.getInt(0).complete(2);
        Assertions.assertEquals(List.of(1, 3), ApiRoot.intStorage.list);
        ApiRoot.futures.getInt(1).complete(4);
        future.join();
        Assertions.assertEquals(List.of(1, 3, 5, 15), ApiRoot.intStorage.list);
    }

    @Test
    public void genericConstructorWithAwaitTest() {
        var future = compileAsync(ApiRoot.class, """
                import java.util.*;
                let names: List<int> = null;
                names = new ArrayList<>(Collections::singletonList(await futures.createInt()));
                intStorage.add(names.get(0));
                intStorage.add(new ArrayList<int>(List::of(await futures.createInt())).get(0));
                """).run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(0).complete(11);
        Assertions.assertEquals(List.of(11), ApiRoot.intStorage.list);
        ApiRoot.futures.getInt(1).complete(22);
        future.join();
        Assertions.assertEquals(List.of(11, 22), ApiRoot.intStorage.list);
    }

    @Test
    public void awaitInConstructorArgumentFailureTest() {
        var future = compileAsync(ApiRoot.class, """
                class Item {
                    constructor(i: int) { intStorage.add(i); }
                }
                try {
                    new Item(await futures.createInt());
                } catch {}
                intStorage.add(7);
                """).run();

        ApiRoot.futures.getInt(0).completeExceptionally(new IllegalStateException());
        future.join();
        Assertions.assertEquals(List.of(7), ApiRoot.intStorage.list);
    }

    @Test
    public void constructorInPatternAndThrowTest() {
        var future = compileAsync(ApiRoot.class, """
                import java.lang.RuntimeException;
                async function message(): string {
                    await futures.create();
                    return "failed";
                }
                if (new RuntimeException(await message()) is RuntimeException ex) {
                    stringStorage.add(ex.getMessage());
                }
                try {
                    throw new RuntimeException(await message());
                } catch (e) {
                    stringStorage.add(e.getMessage());
                }
                """).run();

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertEquals(List.of("failed"), ApiRoot.stringStorage.list);
        ApiRoot.futures.get(1).complete(null);
        future.join();
        Assertions.assertEquals(List.of("failed", "failed"), ApiRoot.stringStorage.list);
    }

    @Test
    public void refBeforeAwaitTest() {
        var future = compileAsync(ApiRoot.class, """
                class Item {
                    constructor(x: ref int, y: int) { intStorage.add(x + y); }
                }
                function add(x: ref int, y: int): void { intStorage.add(x + y); }
                let x = 5;
                new Item(ref x, await futures.createInt());
                let y = 6;
                add(ref y, await futures.createInt());
                """).run();

        // Deliberately do not read either local after its call in the script.
        ApiRoot.futures.getInt(0).complete(10);
        ApiRoot.futures.getInt(1).complete(20);
        future.join();
        Assertions.assertEquals(List.of(15, 26), ApiRoot.intStorage.list);
    }

    @Test
    public void compoundAssignmentWithAwaitedConstructorTest() {
        var future = compileAsync(ApiRoot.class, """
                class Item {
                    value: int;
                    constructor(n: int) { value = n; }
                }
                let item = new Item(11);
                item.value += new Item(await futures.createInt()).value;
                """).run();
        ApiRoot.futures.getInt(0).complete(4);
        future.join();
    }

    @Test
    public void assignmentEvaluationOrderTest() {
        ApiRoot.items = new int[] { 10, 20 };
        var future = compileAsync(ApiRoot.class, """
                function index(i: int): int {
                    intStorage.add(i);
                    return i;
                }
                items[index(0)] += await futures.createInt();
                items[index(1)] = await futures.createInt();
                """).run();

        int[] original = ApiRoot.items;
        Assertions.assertEquals(List.of(0), ApiRoot.intStorage.list);
        original[0] = 100;
        ApiRoot.futures.getInt(0).complete(7);
        Assertions.assertEquals(List.of(0, 1), ApiRoot.intStorage.list);
        ApiRoot.items = new int[2];
        ApiRoot.futures.getInt(1).complete(42);
        future.join();
        Assertions.assertArrayEquals(new int[] { 17, 42 }, original);
        Assertions.assertArrayEquals(new int[2], ApiRoot.items);
    }

    @Test
    public void nestedConstructorAndFunctionArgumentsTest() {
        var future = compileAsync(ApiRoot.class, """
                class Item {
                    value: int;
                    constructor(i: int) { value = i; }
                    constructor(item: Item, i: int) { value = item.value + i; }
                }
                function mark(i: int): int {
                    intStorage.add(i);
                    return i;
                }
                let sum: (int, int) => int = (a, b) => a + b;
                let item = new Item(new Item(mark(await futures.createInt())), await futures.createInt());
                intStorage.add(sum(mark(item.value), await futures.createInt()));
                """).run();

        ApiRoot.futures.getInt(0).complete(2);
        Assertions.assertEquals(List.of(2), ApiRoot.intStorage.list);
        ApiRoot.futures.getInt(1).complete(3);
        Assertions.assertEquals(List.of(2, 5), ApiRoot.intStorage.list);
        ApiRoot.futures.getInt(2).complete(4);
        future.join();
        Assertions.assertEquals(List.of(2, 5, 9), ApiRoot.intStorage.list);
    }

    @Test
    public void methodInvocationTest() {
        String code = """
                intStorage.add(await futures.createInt() + await futures.createInt());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(30));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forLoop1Test() {
        String code = """
                for (let i: int = 0; i < 100; i++) {
                    intStorage.add(i + await futures.createInt());
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        List<Integer> list = new ArrayList<>();
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, list);
        Assertions.assertFalse(future.isDone());

        for (int i = 0; i < 100; i++) {
            ApiRoot.futures.getInt(i).complete(i * 100);
            list.add(i * 100 + i);
            Assertions.assertIterableEquals(ApiRoot.intStorage.list, list);

            if (i < 99) {
                Assertions.assertFalse(future.isDone());
            } else {
                Assertions.assertTrue(future.isDone());
            }
        }
    }

    @Test
    public void forLoop2Test() {
        String code = """
                for (let i: int = await futures.createInt(); i < 10; i++) {
                    intStorage.add(i + await futures.createInt());
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        List<Integer> list = new ArrayList<>();
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, list);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(5);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, list);
        for (int i = 0; i < 5; i++) {
            ApiRoot.futures.getInt(1 + i).complete(10);
            list.add(15 + i);
            Assertions.assertIterableEquals(ApiRoot.intStorage.list, list);

            if (i < 4) {
                Assertions.assertFalse(future.isDone());
            } else {
                Assertions.assertTrue(future.isDone());
            }
        }
    }

    @Test
    public void forLoop3Test() {
        String code = """
                for (let i: int = 0; await futures.createBool(); i++) {
                    intStorage.add(await futures.createInt());
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(true);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(1).complete(true);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(2).complete(true);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(2).complete(30);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20, 30));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(3).complete(false);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20, 30));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forLoop4Test() {
        String code = """
                for (let i: int = 0; i < 100; i += await futures.createInt()) {
                    intStorage.add(i);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0, 10));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0, 10, 30));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(2).complete(30);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0, 10, 30, 60));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(3).complete(40);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0, 10, 30, 60));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forLoopBreakTest() {
        String code = """
                let sum: int = 0;
                for (let i: int = 0; ; i += 1) {
                    if (i == 3) break;
                    sum += await futures.createInt();
                }
                intStorage.add(sum);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(0).complete(5);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(1).complete(10);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(2).complete(15);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(30));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forLoopContinueTest() {
        String code = """
                let sum: int = 0;
                for (let i: int = 0; i < 5; i++) {
                    if (i % 2 == 0) continue;
                    sum += await futures.createInt();
                }
                intStorage.add(sum);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(1).complete(11);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(21));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forLoopNestedTest() {
        String code = """
                let sum: int = 0;
                for (let i: int = 0; i < 3; i++) {
                    for (let j: int = 0; i < 10; j++) {
                        if (j == 5) break;
                    }
                    sum += await futures.createInt();
                }
                intStorage.add(sum);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(0).complete(11);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(1).complete(12);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(2).complete(13);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(36));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forEachLoopTest() {
        String code = """
                let array: int[] = new int[100];
                for (let i: int = 0; i < array.length; i++) {
                    array[i] = i + 1;
                }
                foreach (let value: int in array) {
                    intStorage.add(value + await futures.createInt());
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        List<Integer> list = new ArrayList<>();
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, list);
        Assertions.assertFalse(future.isDone());
        for (int i = 0; i < 100; i++) {
            ApiRoot.futures.getInt(i).complete((i + 1) * 100);
            list.add((i + 1) * 100 + (i + 1));
            Assertions.assertIterableEquals(ApiRoot.intStorage.list, list);

            if (i < 99) {
                Assertions.assertFalse(future.isDone());
            } else {
                Assertions.assertTrue(future.isDone());
            }
        }
    }

    @Test
    public void forEachLoopBreakTest() {
        String code = """
                foreach (let value: int in new int[] { 1, 2, 3, 4, 5 }) {
                    intStorage.add(value + await futures.createInt());
                    if (value == 3) break;
                }
                intStorage.add(10);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11));
        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 22));
        ApiRoot.futures.getInt(2).complete(30);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 22, 33, 10));
    }

    @Test
    public void forEachLoopContinueTest() {
        String code = """
                foreach (let value: int in new int[] { 1, 2, 3, 4, 5 }) {
                    if (value % 2 == 0) continue;
                    intStorage.add(value + await futures.createInt());
                }
                intStorage.add(10);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 23));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(2).complete(30);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 23, 35, 10));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void whileLoopTest() {
        String code = """
                while (await futures.createBool()) {
                    intStorage.add(await futures.createInt());
                }
                intStorage.add(100);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(true);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(10);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(1).complete(true);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(20);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(2).complete(true);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(2).complete(30);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20, 30));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(3).complete(false);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20, 30, 100));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void whileLoopBreakTest() {
        String code = """
                while (true) {
                    let x: int = await futures.createInt();
                    if (x >= 3) break;
                    intStorage.add(x);
                }
                intStorage.add(100);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(1);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(2);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(2).complete(3);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2, 100));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void whileLoopContinueTest() {
        String code = """
                while (true) {
                    let x: int = await futures.createInt();
                    if (x % 2 == 0) continue;
                    intStorage.add(x);
                    if (x >= 5) break;
                }
                intStorage.add(100);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(1);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(1).complete(2);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(2).complete(3);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 3));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(3).complete(4);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 3));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(4).complete(5);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 3, 5, 100));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void return1Test() {
        String code = """
                if (await futures.createBool()) {
                    return;
                }
                intStorage.add(100);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(true);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void return2Test() {
        String code = """
                if (await futures.createBool()) {
                    return;
                }
                intStorage.add(100);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(false);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(100));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void longTest() {
        String code = """
                for (let i: int = 0; i < 3; i++) {
                    longStorage.add(await futures.createLong());
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getLong(0).complete(111L);
        Assertions.assertIterableEquals(ApiRoot.longStorage.list, List.of(111L));

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getLong(1).complete(222L);
        Assertions.assertIterableEquals(ApiRoot.longStorage.list, List.of(111L, 222L));

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getLong(2).complete(333L);
        Assertions.assertIterableEquals(ApiRoot.longStorage.list, List.of(111L, 222L, 333L));

        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void methodInvocationAwaitObjectTest() {
        String code = """
                stringStorage.add((await futures.createBool()).toString());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getBool(0).complete(false);
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("false"));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void futureMethodsTest() {
        String code = """
                let future = futures.create();
                boolStorage.add(future.isDone());
                await future;
                boolStorage.add(future.isDone());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(false));
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(false, true));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void javaTypeFutureMethod() {
        String code = """
                type TestClass = Java::com.zergatul.scripting.tests.compiler.AwaitTests$TestClass;
                
                let future1 = TestClass.externalMethod();
                let result = await future1;
                stringStorage.add(result);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("Hello"));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void cancellationStopsContinuationTest() {
        String code = """
                intStorage.add(1);
                await futures.create();
                intStorage.add(2);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertTrue(future.cancel(false));
        Assertions.assertTrue(future.isCancelled());
        Assertions.assertTrue(ApiRoot.futures.get(0).isCancelled());
        Assertions.assertFalse(ApiRoot.futures.get(0).complete(null));
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
    }

    @Test
    public void cancellationStopsLaterContinuationTest() {
        String code = """
                intStorage.add(1);
                await futures.create();
                intStorage.add(2);
                await futures.create();
                intStorage.add(3);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2));
        Assertions.assertEquals(2, ApiRoot.futures.getVoidCount());

        Assertions.assertTrue(future.cancel(false));
        Assertions.assertTrue(ApiRoot.futures.get(1).isCancelled());
        Assertions.assertFalse(ApiRoot.futures.get(1).complete(null));
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2));
    }

    @Test
    public void cancellationSkipsFinallyTest() {
        String code = """
                try {
                    intStorage.add(1);
                    await futures.create();
                    intStorage.add(2);
                } finally {
                    intStorage.add(3);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertTrue(future.cancel(false));
        Assertions.assertTrue(ApiRoot.futures.get(0).isCancelled());
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
    }

    public static class ApiRoot {
        public static int[] items;
        public static FutureHelper futures;
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static Int64Storage longStorage;
        public static StringStorage stringStorage;
        public static Run run;
    }

    public static class TestClass {
        public static CompletableFuture<String> externalMethod() {
            return CompletableFuture.completedFuture("Hello");
        }
    }
}