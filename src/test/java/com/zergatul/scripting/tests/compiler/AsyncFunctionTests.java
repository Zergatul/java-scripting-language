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

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;

public class AsyncFunctionTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.futures = new FutureHelper();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.int64Storage = new Int64Storage();
        ApiRoot.floatStorage = new FloatStorage();
        ApiRoot.stringStorage = new StringStorage();
    }

    @Test
    public void parameterCapturedOnlyByAwaitedLambdaTest() {
        String code = """
                async function log(read: () => int) {
                    intStorage.add(read());
                }
                async function run(value: int) {
                    await futures.create();
                    await log(() => value);
                }
                await run(42);
                """;

        CompletableFuture<?> future = compileAsync(ApiRoot.class, code).run();
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.get(0).complete(null);
        future.join();
        Assertions.assertEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void nestedLambdasShareAsyncParameterTest() {
        String code = """
                class Counter {
                    async run(value: long) {
                        let increment: () => void = () => value++;
                        let makeReader: int => () => long = offset => () => value + offset;
                        let read = makeReader(7);
                        increment();
                        int64Storage.add(read());
                    }
                }
                await new Counter().run(5000000000L);
                """;

        compileAsync(ApiRoot.class, code).run().join();
        Assertions.assertEquals(List.of(5000000008L), ApiRoot.int64Storage.list);
    }

    @Test
    public void parametersUsedOnlyInAwaitOperandTest() {
        String code = """
                async function log(value: long): void = int64Storage.add(value);
                async function run(value: long, offset: int): void {
                    await futures.create();
                    await log(value + offset);
                }
                await run(5000000000L, 7);
                """;

        CompletableFuture<?> future = compileAsync(ApiRoot.class, code).run();
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.get(0).complete(null);
        future.join();
        Assertions.assertEquals(List.of(5000000007L), ApiRoot.int64Storage.list);
    }

    @Test
    public void inferFutureReturningMethodTest() {
        String code = """
                let create = futures.createInt;
                intStorage.add(await create());
                """;

        CompletableFuture<?> future = compileAsync(ApiRoot.class, code).run();
        ApiRoot.futures.getInt(0).complete(42);
        future.join();

        Assertions.assertIterableEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void inferMethodReferenceAcrossAwaitTest() {
        String code = """
                let text = "abc";
                await futures.create();
                let upper = text.toUpper;
                await futures.create();
                stringStorage.add(upper());
                """;

        CompletableFuture<?> future = compileAsync(ApiRoot.class, code).run();
        ApiRoot.futures.get(0).complete(null);
        ApiRoot.futures.get(1).complete(null);
        future.join();

        Assertions.assertIterableEquals(List.of("ABC"), ApiRoot.stringStorage.list);
    }

    @Test
    public void inferMethodOnAwaitedReceiverTest() {
        String code = """
                async function getText(): string = "abc";
                let upper = (await getText()).toUpper;
                stringStorage.add(upper());
                """;

        compileAsync(ApiRoot.class, code).run().join();

        Assertions.assertIterableEquals(List.of("ABC"), ApiRoot.stringStorage.list);
    }

    @Test
    public void noAwaitTest() {
        String code = """
                async function func(): void {
                    intStorage.add(123);
                }
                
                await func();
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void voidTest() {
        String code = """
                async function func(): void {
                    await futures.create();
                    intStorage.add(123);
                }
                
                await func();
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void intTest() {
        String code = """
                async function func(): int {
                    await futures.create();
                    return 20;
                }
                
                intStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(20));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void floatTest() {
        String code = """
                async function func(): float {
                    await futures.create();
                    return 20;
                }
                
                floatStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.floatStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.floatStorage.list, List.of(20.0));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void stringTest() {
        String code = """
                async function func(): string {
                    await futures.create();
                    return "test";
                }
                
                stringStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of());
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("test"));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forLoopSyncReturn() {
        String code = """
                async function func(): int {
                    for (let i: int = 0; i < 100; i++) {
                        if (i == 2) return i;
                    }
                    return 0;
                }
                
                intStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertTrue(future.isDone());
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2));
    }

    @Test
    public void forLoopAsyncReturn() {
        String code = """
                async function func(): void {
                    for (let i: int = 0; i < 100; i++) {
                        await futures.create();
                        if (i == 2) return;
                    }
                }
                
                await func();
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(2).complete(null);
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void forEachLoopSyncReturn() {
        String code = """
                async function func(): int {
                    foreach (let i: int in new int[] { 0, 1, 2, 3, 4, 5 }) {
                        if (i == 2) return i;
                    }
                    return 0;
                }
                
                intStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertTrue(future.isDone());
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2));
    }

    @Test
    public void forEachLoopAsyncReturn() {
        String code = """
                async function func(): int {
                    foreach (let i: int in new int[] { 0, 1, 2, 3, 4, 5 }) {
                        await futures.create();
                        if (i == 2) return i;
                    }
                    return 0;
                }
                
                intStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(2).complete(null);
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void whileLoopSyncReturn() {
        String code = """
                async function func(): int {
                    let i: int = 0;
                    while (i < 100) {
                        if (i == 2) return i;
                        i++;
                    }
                    return 0;
                }
                
                intStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertTrue(future.isDone());
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2));
    }

    @Test
    public void whileLoopAsyncReturn() {
        String code = """
                async function func(): int {
                    let i: int = 0;
                    while (i < 100) {
                        await futures.create();
                        if (i == 2) return i;
                        i++;
                    }
                    return 0;
                }
                
                intStorage.add(await func());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(0).complete(null);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(1).complete(null);
        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.get(2).complete(null);
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void parametersTest1() {
        String code = """
                async function func(x: int): int {
                    return await futures.createInt() + x;
                }
                
                intStorage.add(await func(100));
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(23);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void parametersTest2() {
        String code = """
                async function func(a: float, b: float): float {
                    return await futures.createFloat() + a * a + b * b * b;
                }
                
                floatStorage.add(await func(1.5, 2));
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getFloat(0).complete(0.0125);
        Assertions.assertIterableEquals(ApiRoot.floatStorage.list, List.of(10.2625));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void parametersTest3() {
        String code = """
                async function func(x1: int, x2: long, x3: int): long {
                    return await futures.createInt() + x1 + x2 + x3;
                }
                
                int64Storage.add(await func(100, 200, 300));
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());

        ApiRoot.futures.getInt(0).complete(23);
        Assertions.assertIterableEquals(ApiRoot.int64Storage.list, List.of(623L));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void nonAsyncMainContextTest() {
        String code = """
                async function func1(x: int): int {
                    return await futures.createInt() + x;
                }
                
                async function func2(): void {
                    intStorage.add(await func1(10) + await func1(100));
                }
                
                func2();
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertTrue(ApiRoot.intStorage.list.isEmpty());

        ApiRoot.futures.getInt(0).complete(1);
        ApiRoot.futures.getInt(1).complete(2);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(113));
    }

    @Test
    public void privateFieldFromAsyncClassMethodTest() {
        String code = """
                class Class {
                    private value: int;

                    constructor(value: int) {
                        this.value = value;
                    }

                    async getValue(): int = value;
                }

                intStorage.add(await new Class(17).getValue());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(17), ApiRoot.intStorage.list);
    }

    @Test
    public void protectedFieldFromAsyncClassMethodTest() {
        String code = """
                class Class {
                    protected value: int;

                    constructor(value: int) {
                        this.value = value;
                    }

                    async getValue(): int = value;
                }

                intStorage.add(await new Class(23).getValue());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(23), ApiRoot.intStorage.list);
    }

    @Test
    public void privateMethodFromAsyncClassMethodTest() {
        String code = """
                class Class {
                    private getValue(): int = 31;

                    async execute(): int = getValue();
                }

                intStorage.add(await new Class().execute());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(31), ApiRoot.intStorage.list);
    }

    @Test
    public void protectedMethodFromAsyncClassMethodTest() {
        String code = """
                class Class {
                    protected getValue(): int = 37;

                    async execute(): int = getValue();
                }

                intStorage.add(await new Class().execute());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(37), ApiRoot.intStorage.list);
    }

    @Test
    public void protectedJavaFieldFromAsyncClassMethodTest() {
        String code = """
                class Class : Java::com.zergatul.scripting.tests.compiler.AsyncFunctionTests$ProtectedBase {
                    async getValue(): int = value;
                }

                intStorage.add(await new Class().getValue());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(43), ApiRoot.intStorage.list);
    }

    @Test
    public void protectedJavaMethodFromAsyncClassMethodTest() {
        String code = """
                class Class : Java::com.zergatul.scripting.tests.compiler.AsyncFunctionTests$ProtectedBase {
                    async execute(): int = getProtectedValue();
                }

                intStorage.add(await new Class().execute());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(47), ApiRoot.intStorage.list);
    }

    @Test
    public void protectedJavaBaseMethodFromAsyncClassMethodTest() {
        String code = """
                class Class : Java::com.zergatul.scripting.tests.compiler.AsyncFunctionTests$ProtectedBase {
                    async execute(): int = base.getProtectedValue();
                }

                intStorage.add(await new Class().execute());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(47), ApiRoot.intStorage.list);
    }

    @Test
    public void nonPublicMembersAfterAwaitFromAsyncClassMethodTest() {
        String code = """
                class Class : Java::com.zergatul.scripting.tests.compiler.AsyncFunctionTests$ProtectedBase {
                    private ownValue: int;

                    constructor(value: int) {
                        ownValue = value;
                    }

                    private getOwnValue(): int = ownValue + 2;

                    async execute(): int {
                        await futures.create();
                        return ownValue + getOwnValue() + value + base.getProtectedValue();
                    }
                }

                intStorage.add(await new Class(5).execute());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.get(0).complete(null);
        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(102), ApiRoot.intStorage.list);
    }

    @Test
    public void privateConstructorFromAsyncClassMethodTest() {
        String code = """
                class Class {
                    private value: int;

                    public constructor() : this(0) {}

                    private constructor(value: int) {
                        this.value = value;
                    }

                    private getValue(): int = value;

                    async createAndGetValue(): int = new Class(41).getValue();
                }

                intStorage.add(await new Class().createAndGetValue());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(41), ApiRoot.intStorage.list);
    }

    @Test
    public void privateAndProtectedMembersFromNestedLambdaAfterAwaitTest() {
        String code = """
                type Run = Java::com.zergatul.scripting.tests.compiler.helpers.Run;

                class Class : Java::com.zergatul.scripting.tests.compiler.AsyncFunctionTests$ProtectedBase {
                    private ownValue: int;

                    async execute(): int {
                        await futures.create();
                        let self = this;
                        new Run().once(() => {
                            new Run().once(() => {
                                self.ownValue += self.value;
                                self.ownValue += self.getProtectedValue();
                            });
                        });
                        return ownValue;
                    }
                }

                intStorage.add(await new Class().execute());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.get(0).complete(null);
        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(90), ApiRoot.intStorage.list);
    }

    @Test
    public void privateMembersFromLambdaSurvivingAwaitTest() {
        String code = """
                type Runnable = Java::java.lang.Runnable;

                class Class {
                    private value: int;

                    private setValue(value: int): void {
                        this.value = value;
                    }

                    async execute(): int {
                        let self = this;
                        let action: Runnable = () => self.setValue(73);
                        await futures.create();
                        action.run();
                        return value;
                    }
                }

                intStorage.add(await new Class().execute());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.get(0).complete(null);
        Assertions.assertDoesNotThrow(future::join);
        Assertions.assertIterableEquals(List.of(73), ApiRoot.intStorage.list);
    }

    @Test
    public void missingAwaitTest() {
        String code = """
                async function count(): int = 1;
                let x: int = count();
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.CannotImplicitlyConvert, new SingleLineTextRange(2, 14, 46, 7), "Future<int>", "int")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void cancellationCascadesIntoNestedAsyncFunctionTest() {
        String code = """
                async function func(): void {
                    intStorage.add(1);
                    await futures.create();
                    intStorage.add(2);
                }

                await func();
                intStorage.add(3);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
        Assertions.assertTrue(future.cancel(false));
        Assertions.assertTrue(ApiRoot.futures.get(0).isCancelled());
        Assertions.assertFalse(ApiRoot.futures.get(0).complete(null));
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
    }

    public static class ApiRoot {
        public static FutureHelper futures;
        public static IntStorage intStorage;
        public static Int64Storage int64Storage;
        public static FloatStorage floatStorage;
        public static StringStorage stringStorage;
    }

    @SuppressWarnings("unused")
    public static class ProtectedBase {
        protected int value = 43;

        protected int getProtectedValue() {
            return 47;
        }
    }
}