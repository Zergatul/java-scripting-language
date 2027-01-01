package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.compiler.InstanceCompilationResult;
import com.zergatul.scripting.compiler.Compiler;
import com.zergatul.scripting.tests.compiler.helpers.FutureHelper;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.Run;
import com.zergatul.scripting.type.SType;
import com.zergatul.scripting.type.SVoidType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class CompileConsumerTests {

    @BeforeEach
    public void clean() {
        ApiRoot.run = new Run();
        ApiRoot.futures = new FutureHelper();
        ApiRoot.intStorage = new IntStorage();
    }

    @Test
    public void intConsumerBasicTest() {
        String code = """
                intStorage.add(value);
                """;

        IntConsumer program = compile(code, IntConsumer.class);
        program.accept(123);
        program.accept(321);

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(123, 321));
    }

    @Test
    public void intConsumerCapture1Test() {
        String code = """
                run.once(() => intStorage.add(value + 100));
                """;

        IntConsumer program = compile(code, IntConsumer.class);
        program.accept(12);
        program.accept(13);
        program.accept(14);

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(112, 113, 114));
    }

    @Test
    public void intConsumerCapture2Test() {
        String code = """
                run.multiple(2, () => {
                    run.multiple(3, () => {
                        intStorage.add(value * value);
                    });
                });
                """;

        IntConsumer program = compile(code, IntConsumer.class);
        program.accept(3);

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(9, 9, 9, 9, 9, 9));
    }

    @Test
    public void captureAfterLongParameterTest() {
        LongIntConsumer program = compile("run.once(() => intStorage.add(value));", LongIntConsumer.class);
        program.accept(1L, 42);
        program.accept(2L, 17);
        Assertions.assertEquals(List.of(42, 17), ApiRoot.intStorage.list);
    }

    @Test
    public void captureAfterDoubleParameterTest() {
        DoubleIntConsumer program = compile("""
                intStorage.add(value);
                run.once(() => run.once(() => intStorage.add(value + 1)));
                """, DoubleIntConsumer.class);
        program.accept(1.5, 23);
        Assertions.assertEquals(List.of(23, 24), ApiRoot.intStorage.list);
    }

    @Test
    public void await1Test() {
        String code = """
                intStorage.add(value);
                await futures.create();
                """;

        AsyncIntConsumer program = compileAsync(code, AsyncIntConsumer.class, SVoidType.instance);
        program.accept(2);

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2));
    }

    @Test
    public void await2Test() {
        String code = """
                intStorage.add(value);
                await futures.create();
                intStorage.add(value * value);
                await futures.create();
                intStorage.add(value * value * value);
                await futures.create();
                intStorage.add(value * value * value * value);
                """;

        AsyncIntConsumer program = compileAsync(code, AsyncIntConsumer.class, SVoidType.instance);
        program.accept(2);

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2));
        ApiRoot.futures.get(0).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2, 4));
        ApiRoot.futures.get(1).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2, 4, 8));
        ApiRoot.futures.get(2).complete(null);
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2, 4, 8, 16));
    }

    @Test
    public void asyncConsumerParameterCapturedByLambdaTest() {
        String code = """
                await futures.create();
                run.once(() => intStorage.add(value));
                """;

        AsyncLongIntConsumer program = compileAsync(code, AsyncLongIntConsumer.class, SVoidType.instance);
        CompletableFuture<?> future = program.accept(1L, 42);
        ApiRoot.futures.get(0).complete(null);
        future.join();
        Assertions.assertEquals(List.of(42), ApiRoot.intStorage.list);

        program = compileAsync(code + "intStorage.add(value);", AsyncLongIntConsumer.class, SVoidType.instance);
        future = program.accept(2L, 17);
        ApiRoot.futures.get(1).complete(null);
        future.join();
        Assertions.assertEquals(List.of(42, 17, 17), ApiRoot.intStorage.list);
    }

    @Test
    public void blockPosConsumer1Test() {
        String code = """
                run.once(() => {
                    run.once(() => {
                        intStorage.add(x);
                        intStorage.add(y);
                        intStorage.add(z);
                    });
                });
                """;

        BlockPosConsumer program = compile(code, BlockPosConsumer.class);
        program.accept(23, 24, 25);

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(23, 24, 25));
    }

    @Test
    public void blockPosConsumer2Test() {
        String code = """
                function func1(x: int, y: int, z: int): void {
                    intStorage.add(x);
                    intStorage.add(y);
                    intStorage.add(z);
                }
                
                function func2(a: int, b: int, c: int): void {
                    intStorage.add(a);
                    intStorage.add(b);
                    intStorage.add(c);
                }
                
                func1(x, y, z);
                func2(x, y, z);
                """;

        BlockPosConsumer program = compile(code, BlockPosConsumer.class);
        program.accept(23, 24, 25);

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(23, 24, 25, 23, 24, 25));
    }

    private static <T> T compile(String code, Class<T> clazz) {
        Compiler compiler = new Compiler(new CompilationParametersBuilder()
                .setRoot(ApiRoot.class)
                .setInterface(clazz)
                .build());
        InstanceCompilationResult result = compiler.compileInstance(code);
        Assertions.assertTrue(result.isSuccess());
        return result.getProgram();
    }

    private static <T> T compileAsync(String code, Class<T> clazz, SType returnType) {
        Compiler compiler = new Compiler(new CompilationParametersBuilder()
                .setRoot(ApiRoot.class)
                .setInterface(clazz)
                .setAsyncReturnType(returnType)
                .build());
        InstanceCompilationResult result = compiler.compileInstance(code);
        Assertions.assertTrue(result.isSuccess());
        return result.getProgram();
    }

    public static class ApiRoot {
        public static Run run;
        public static FutureHelper futures;
        public static IntStorage intStorage;
    }

    @FunctionalInterface
    public interface IntConsumer {
        void accept(int value);
    }

    @FunctionalInterface
    public interface AsyncIntConsumer {
        CompletableFuture<?> accept(int value);
    }

    public interface LongIntConsumer {
        void accept(long prefix, int value);
    }

    public interface DoubleIntConsumer {
        void accept(double prefix, int value);
    }

    public interface AsyncLongIntConsumer {
        CompletableFuture<?> accept(long prefix, int value);
    }

    public interface BlockPosConsumer {
        void accept(int x, int y, int z);
    }
}