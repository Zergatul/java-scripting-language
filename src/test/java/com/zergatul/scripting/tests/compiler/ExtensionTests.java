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

import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;

public class ExtensionTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.int64Storage = new Int64Storage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.futures = new FutureHelper();
    }

    @Test
    public void int32Test() {
        String code = """
                extension(int) {
                    next(): int = this + 1;
                    more(x: int): int = this + x;
                }
                
                intStorage.add((10).next());
                intStorage.add((10).more(5));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 15));
    }

    @Test
    public void int64Test() {
        String code = """
                extension(int64) {
                    next(): int64 = this + 1;
                    more(x: long): int64 = this + x;
                }
                
                let x: int64 = 10;
                int64Storage.add(x.next());
                int64Storage.add(x.more(5));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.int64Storage.list, List.of(11L, 15L));
    }

    @Test
    public void intArrayTest() {
        String code = """
                extension(int[]) {
                    contains(value: int): boolean {
                        for (let i: int = 0; i < this.length; i++) {
                            if (this[i] == value) {
                                return true;
                            }
                        }
                        return false;
                    }
                }
                
                boolStorage.add([1].contains(1));
                boolStorage.add([2].contains(3));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true, false));
    }

    @Test
    public void conflictWithInstanceMethodTest() {
        String code = """
                extension(MyClass) {
                    myMethod(): void {}
                }
                class MyClass {
                    myMethod(): void {}
                }
                """;

        comparator.assertEquals(List.of(
                        new DiagnosticMessage(
                                BinderErrors.MethodAlreadyDeclared,
                                new SingleLineTextRange(2, 5, 25, 8))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void conflictWithExtensionMethodTest() {
        String code = """
                extension(MyClass) {
                    myMethod(array: long[]): void {}
                    lol(strings: string[]): void {}
                }
                class MyClass {
                    myMethod(array: int[]): void {}
                }
                extension(MyClass) {
                    lol(strings: string[]): int = 1;
                }
                """;

        comparator.assertEquals(List.of(
                        new DiagnosticMessage(
                                BinderErrors.ExtensionMethodAlreadyDeclared,
                                new SingleLineTextRange(9, 5, 175, 3))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void extensionFromClassTest() {
        String code = """
                extension(int) {
                    next(): int = this + 1;
                }
                class Test {
                    inc(value: int): int = value.next();
                }
                
                intStorage.add(new Test().inc(123));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(124));
    }

    @Test
    public void asyncVoidTest() {
        String code = """
                extension(int) {
                    async wait(): void {
                        for (let i: int = 0; i < this; i++) {
                            await futures.create();
                        }
                    }
                }
                
                await (3).wait();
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
    public void receiverAndParameterUsedOnlyInAwaitOperandTest() {
        AsyncRunnable program = compileAsync(ApiRoot.class, """
                async function log(value: int): void = intStorage.add(value);
                extension(int) {
                    async record(offset: int): void {
                        await futures.create();
                        await log(this + offset);
                    }
                }
                await (10).record(3);
                """);

        CompletableFuture<?> future = program.run();
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.get(0).complete(null);
        future.join();
        Assertions.assertEquals(List.of(13), ApiRoot.intStorage.list);
    }

    @Test
    public void asyncValueTest() {
        String code = """
                extension(int) {
                    async sum(): int {
                        let result: int = 0;
                        for (let i: int = 0; i < this; i++) {
                            result += await futures.createInt();
                        }
                        return result;
                    }
                }
                
                intStorage.add(await (3).sum());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(0).complete(3);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(1).complete(4);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(2).complete(5);
        Assertions.assertTrue(future.isDone());
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(12));
    }

    @Test
    public void capturingVariableTest() {
        String code = """
                extension(int) {
                    createMultiplier(): int => int {
                        let self: int = this;
                        return x => x * self;
                    }
                }
                
                let mult0 = (0).createMultiplier();
                let mult1 = (1).createMultiplier();
                let mult3 = (3).createMultiplier();
                intStorage.add(mult0(5));
                intStorage.add(mult1(5));
                intStorage.add(mult3(5));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0, 5, 15));
    }

    @Test
    public void capturingParameterTest() {
        String code = """
                extension(int) {
                    createLinearFunction(add: int): int => int {
                        let self: int = this;
                        return x => x * self + add;
                    }
                }
                
                let func = (10).createLinearFunction(7);
                intStorage.add(func(1));
                intStorage.add(func(2));
                intStorage.add(func(3));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(17, 27, 37));
    }

    @Test
    public void javaTypeTest() {
        String code = """
                extension(Java::java.util.Hashtable) {
                    getInt(key: string): int {
                        let value = this.get(key);
                        if (value is int) {
                            return value as int;
                        } else {
                            return 0;
                        }
                    }
                }
                
                let table = new Java::java.util.Hashtable();
                table.put("key1", 123);
                table.put("key2", "");
                intStorage.add(table.getInt("key1"));
                intStorage.add(table.getInt("key2"));
                intStorage.add(table.getInt("key3"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123, 0, 0));
    }

    @Test
    public void classInheritanceTest() {
        String code = """
                extension(Java::java.util.Dictionary) {
                    getInt(key: string): int {
                        let value = this.get(key);
                        if (value is int) {
                            return value as int;
                        } else {
                            return 0;
                        }
                    }
                }
                
                let table = new Java::java.util.Hashtable();
                table.put("key1", 123);
                table.put("key2", "");
                intStorage.add(table.getInt("key1"));
                intStorage.add(table.getInt("key2"));
                intStorage.add(table.getInt("key3"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123, 0, 0));
    }

    @Test
    public void interfaceInheritanceTest() {
        String code = """
                extension(Java::java.util.Map) {
                    getInt(key: string): int {
                        let value = this.get(key);
                        if (value is int) {
                            return value as int;
                        } else {
                            return 0;
                        }
                    }
                }
                
                let table = new Java::java.util.Hashtable();
                table.put("key1", 123);
                table.put("key2", "");
                intStorage.add(table.getInt("key1"));
                intStorage.add(table.getInt("key2"));
                intStorage.add(table.getInt("key3"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123, 0, 0));
    }

    @Test
    public void unaryOperationTest() {
        String code = """
                extension(string) {
                    operator [+] (str: string): int {
                        let value: int;
                        if (int.tryParse(str, ref value)) {
                            return value;
                        } else {
                            return int.MIN_VALUE;
                        }
                    }
                }
                
                intStorage.add(+"");
                intStorage.add(+"100");
                intStorage.add(+"123");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(Integer.MIN_VALUE, 100, 123));
    }

    @Test
    public void binaryOperationTest() {
        String code = """
                extension(string) {
                    operator [/] (str: string, ch: char): string[] = str.split(ch);
                }
                
                let str = "hello world! bye world!";
                let parts = str / ' ';
                foreach (let part in parts) {
                    stringStorage.add(part);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello", "world!", "bye", "world!"));
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static Int64Storage int64Storage;
        public static StringStorage stringStorage;
        public static FutureHelper futures;
    }
}