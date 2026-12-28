package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.AsyncRunnable;
import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.MultiLineTextRange;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.parser.ParserErrors;
import com.zergatul.scripting.tests.compiler.helpers.FutureHelper;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.ObjectStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Member;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;

public class ClassTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.objectStorage = new ObjectStorage();
        ApiRoot.futures = new FutureHelper();
    }

    @Test
    public void basicTest() {
        String code = """
                class Class{}
                
                let x: Class = new Class();
                stringStorage.add(#typeof(x).name);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("Class"));
    }

    @Test
    public void functionTest() {
        String code = """
                function func(c: Class): Class { return c; }
                class Class {}
                
                stringStorage.add(#typeof(func(new Class())).name);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("Class"));
    }

    @Test
    public void staticVariableTest() {
        String code = """
                static cc: Class = new Class();
                class Class {}
                
                stringStorage.add(#typeof(cc).name);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("Class"));
    }

    @Test
    public void classRedefineTest() {
        String code = """
                class Class {}
                class Class {}
                
                let c: Class = new Class();
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.SymbolAlreadyDeclared, new SingleLineTextRange(2, 7, 21, 5), "Class")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void fieldTest() {
        String code = """
                class Class {
                    x: int;
                }
                
                let c: Class = new Class();
                c.x = 123;
                c.x++;
                c.x += 2;
                intStorage.add(c.x);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(126));
    }

    @Test
    public void memberVisibilityTest() throws Exception {
        String code = """
                class Class {
                    defaultField: int;
                    public publicField: int;
                    protected protectedField: int;
                    private privateField: int;

                    public constructor() : this(7) {}
                    private constructor(value: int) {
                        privateField = value;
                    }

                    defaultMethod(): int = defaultField;
                    public publicMethod(): int = publicField;
                    protected protectedMethod(): int = protectedField;
                    private privateMethod(): int = privateField;

                    public callPrivate(other: Class): int = other.privateField + other.privateMethod();
                }

                let instance = new Class();
                objectStorage.add(instance);
                intStorage.add(instance.callPrivate(new Class()));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(14), ApiRoot.intStorage.list);
        Class<?> clazz = ApiRoot.objectStorage.list.getFirst().getClass();

        assertVisibility(clazz.getDeclaredField("defaultField"), Modifier.PUBLIC);
        assertVisibility(clazz.getDeclaredField("publicField"), Modifier.PUBLIC);
        assertVisibility(clazz.getDeclaredField("protectedField"), Modifier.PROTECTED);
        assertVisibility(clazz.getDeclaredField("privateField"), Modifier.PRIVATE);

        assertVisibility(clazz.getDeclaredMethod("defaultMethod"), Modifier.PUBLIC);
        assertVisibility(clazz.getDeclaredMethod("publicMethod"), Modifier.PUBLIC);
        assertVisibility(clazz.getDeclaredMethod("protectedMethod"), Modifier.PROTECTED);
        assertVisibility(clazz.getDeclaredMethod("privateMethod"), Modifier.PRIVATE);

        assertVisibility(clazz.getDeclaredConstructor(), Modifier.PUBLIC);
        assertVisibility(clazz.getDeclaredConstructor(int.class), Modifier.PRIVATE);
    }

    @Test
    public void privateMembersOnCapturedThisInLambdaTest() {
        String code = """
                typealias Run = Java::com.zergatul.scripting.tests.compiler.helpers.Run;

                class Class {
                    private field: int;

                    private add(value: int): void {
                        field += value;
                    }

                    public execute(): void {
                        let self = this;
                        new Run().once(() => {
                            self.field = 100;
                            self.add(23);
                            intStorage.add(self.field);
                        });
                    }
                }

                new Class().execute();
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(123), ApiRoot.intStorage.list);
    }

    @Test
    public void privateConstructorFromLambdaTest() {
        String code = """
                typealias Run = Java::com.zergatul.scripting.tests.compiler.helpers.Run;

                class Class {
                    private value: int;

                    public constructor() : this(0) {}

                    private constructor(value: int) {
                        this.value = value;
                    }

                    private getValue(): int = value;

                    public execute(): void {
                        new Run().once(() => {
                            let instance = new Class(53);
                            intStorage.add(instance.getValue());
                        });
                    }
                }

                new Class().execute();
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(53), ApiRoot.intStorage.list);
    }

    @Test
    public void privateMembersFromNestedLambdaTest() {
        String code = """
                typealias Run = Java::com.zergatul.scripting.tests.compiler.helpers.Run;

                class Class {
                    private value: int;

                    private add(delta: int): void {
                        value += delta;
                    }

                    public execute(): void {
                        let self = this;
                        let outer: int = 7;
                        new Run().once(() => {
                            let inner: int = 11;
                            new Run().once(() => {
                                self.add(outer + inner);
                                intStorage.add(self.value);
                            });
                        });
                    }
                }

                new Class().execute();
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(18), ApiRoot.intStorage.list);
    }

    @Test
    public void privateMembersFromDeferredGenericLambdaTest() {
        String code = """
                typealias Run = Java::com.zergatul.scripting.tests.compiler.helpers.Run;

                class Class {
                    private value: int;

                    public createHandler(): Run {
                        let run = new Run();
                        let self = this;
                        run.onInteger(delta => self.value += delta);
                        return run;
                    }

                    public getValue(): int = value;
                }

                let instance = new Class();
                let run = instance.createHandler();
                run.triggerInteger(59);
                intStorage.add(instance.getValue());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(59), ApiRoot.intStorage.list);
    }

    @Test
    public void privateMemberCannotBeAccessedOutsideClassTest() {
        String code = """
                class Class {
                    private value: int;
                }

                new Class().⟦value⟧ = 1;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class,
                code,
                "⟦⟧",
                BinderErrors.MemberDoesNotExist,
                "Class",
                "value");
    }

    @Test
    public void protectedMemberCannotBeAccessedOutsideClassTest() {
        String code = """
                class Class {
                    protected method(): void {}
                }

                new Class().⟦method⟧();
                """;

        comparator.assertDiagnostics(
                ApiRoot.class,
                code,
                "⟦⟧",
                BinderErrors.MemberDoesNotExist,
                "Class",
                "method");
    }

    @Test
    public void privateConstructorCannotBeCalledOutsideClassTest() {
        String code = """
                class Class {
                    private constructor() {}
                }

                ⟦new Class()⟧;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class,
                code,
                "⟦⟧",
                BinderErrors.NoOverloadedConstructors,
                "Class",
                0,
                "No candidates");
    }

    @Test
    public void visibilityModifierOnFunctionTest() {
        String code = """
                ⟦private⟧ function test(): void {}
                """;

        comparator.assertDiagnostics(ApiRoot.class, code, "⟦⟧", BinderErrors.VisibilityModifierNotAllowed);
    }

    @Test
    public void visibilityModifierOnExtensionMethodTest() {
        String code = """
                extension(int) {
                    ⟦protected⟧ method(): void {}
                }
                """;

        comparator.assertDiagnostics(ApiRoot.class, code, "⟦⟧", BinderErrors.VisibilityModifierNotAllowed);
    }

    @Test
    public void privateVirtualMethodTest() {
        String code = """
                class Class {
                    ⟦private⟧ virtual method(): void {}
                }
                """;

        comparator.assertDiagnostics(ApiRoot.class, code, "⟦⟧", BinderErrors.PrivateMethodCannotBeVirtual);
    }

    @Test
    public void conflictingVisibilityModifiersTest() {
        String code = """
                class Class {
                    public ⟦private⟧ value: int;
                }
                """;

        comparator.assertDiagnostics(ApiRoot.class, code, "⟦⟧", ParserErrors.ConflictingVisibilityModifiers);
    }

    @Test
    public void invalidConstructorModifierTest() {
        String code = """
                class Class {
                    ⟦async⟧ constructor() {}
                }
                """;

        comparator.assertDiagnostics(ApiRoot.class, code, "⟦⟧", ParserErrors.ClassMemberModifiersNotAllowed);
    }

    @Test
    public void selfReferenceTest() {
        String code = """
                class ListItem {
                    next: ListItem;
                }
                
                function len(item: ListItem): int {
                    if (item.next is ListItem) {
                        return len(item.next) + 1;
                    } else {
                        return 1;
                    }
                }
                
                let items = new ListItem[10];
                for (let i = 0; i < items.length; i++) {
                    items[i] = new ListItem();
                }
                
                for (let i = 0; i < items.length - 1; i++) {
                    items[i].next = items[i + 1];
                }
                
                intStorage.add(len(items[0]));
                intStorage.add(len(items[1]));
                intStorage.add(len(items[5]));
                intStorage.add(len(items[9]));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 9, 5, 1));
    }

    @Test
    public void fieldRedefineTest() {
        String code = """
                class Item {
                    val: int;
                    val: int;
                }
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.MemberAlreadyDeclared, new SingleLineTextRange(3, 5, 31, 3), "val")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void castToObjectTest() {
        String code = """
                class Class {}
                
                objectStorage.add(new Class());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertEquals(ApiRoot.objectStorage.list.size(), 1);
        Assertions.assertEquals(ApiRoot.objectStorage.list.getFirst().getClass().getSimpleName(), "Class");
    }

    @Test
    public void constructorTest1() {
        String code = """
                class Class {
                    constructor(x: int) {
                        this.x = x;
                    }
                    x: int;
                }
                
                let c = new Class(10);
                intStorage.add(c.x);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10));
    }

    @Test
    public void constructorTest2() {
        String code = """
                class Class {
                    constructor(b: boolean, x: int) {
                        if (b) {
                            this.x = x + x;
                        } else {
                            this.x = x * x;
                        }
                    }
                    x: int;
                }
                
                let c1 = new Class(false, 10);
                let c2 = new Class(true, 20);
                intStorage.add(c1.x);
                intStorage.add(c2.x);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(100, 40));
    }

    @Test
    public void constructorTest3() {
        String code = """
                function sum(entry: TreeEntry): int {
                    let total: int = entry.value;
                    if (entry.left is TreeEntry) {
                        total += entry.left.value;
                    }
                    if (entry.right is TreeEntry) {
                        total += entry.right.value;
                    }
                    return total;
                }
                
                class TreeEntry {
                    constructor(value: int) {
                        this.value = value;
                    }
                    constructor(left: TreeEntry, right: TreeEntry, value: int) {
                        this.left = left;
                        this.right = right;
                        this.value = value;
                    }
                    left: TreeEntry;
                    right: TreeEntry;
                    value: int;
                }
                
                let tree = new TreeEntry(
                    new TreeEntry(10),
                    new TreeEntry(20),
                    50);
                intStorage.add(sum(tree));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(80));
    }

    @Test
    public void constructorTest4() {
        String code = """
                class Fib {
                    constructor(value: int) {
                        if (value <= 2) {
                            this.value = 1;
                        } else {
                            this.value = new Fib(value - 1).value + new Fib(value - 2).value;
                        }
                    }
                    value: int;
                }
                
                intStorage.add(new Fib(8).value);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(21));
    }

    @Test
    public void constructorRedefineTest() {
        String code = """
                class Test {
                    constructor(s1: Test, s2: Test) {}
                    constructor(t1: Test, t2: Test) {}
                }
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.ConstructorAlreadyDeclared, new SingleLineTextRange(3, 5, 56, 11))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void methodTest1() {
        String code = """
                class Class {
                    add(x: int): void {
                        intStorage.add(x);
                    }
                }
                
                let c = new Class();
                c.add(5);
                c.add(3);
                c.add(1);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(5, 3, 1));
    }

    @Test
    public void methodTest2() {
        String code = """
                class Class {
                    add(x: int): void {
                        intStorage.add(x);
                    }
                    add(x: int, y: int): void {
                        intStorage.add(x + y);
                    }
                    add(x: int, y: int, z: int): void {
                        intStorage.add(x + y + z);
                    }
                    add(s: string): void {
                        stringStorage.add(s);
                    }
                }
                
                let c = new Class();
                c.add(5);
                c.add(3, 5);
                c.add(1, 3, 5);
                c.add("qq");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(5, 8, 9));
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("qq"));
    }

    @Test
    public void methodTest3() {
        String code = """
                class Class {
                    inc(x: int): int {
                        return x + 1;
                    }
                }
                
                intStorage.add(new Class().inc(5));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(6));
    }

    @Test
    public void methodTest4() {
        String code = """
                class Class {
                    factorial1(x: int): int {
                        return x > 1 ? x * this.factorial2(x - 1) : 1;
                    }
                    factorial2(x: int): int {
                        return x > 1 ? x * this.factorial3(x - 1) : 1;
                    }
                    factorial3(x: int): int {
                        return x > 1 ? x * this.factorial1(x - 1) : 1;
                    }
                }
                
                intStorage.add(new Class().factorial1(10));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(3628800));
    }

    @Test
    public void methodTest5() {
        String code = """
                class Calculator {
                    factorial(x: int): int {
                        let c1 = new Class1();
                        let c2 = new Class2();
                        if (x % 2 == 0) {
                            return c1.factorial(x, c2);
                        } else {
                            return c2.factorial(x, c1);
                        }
                    }
                }
                class Class1 {
                    factorial(x: int, c: Class2): int {
                        return x > 1 ? x * c.factorial(x - 1, this) : 1;
                    }
                }
                class Class2 {
                    factorial(x: int, c: Class1): int {
                        return x > 1 ? x * c.factorial(x - 1, this) : 1;
                    }
                }
                
                intStorage.add(new Calculator().factorial(10));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(3628800));
    }

    @Test
    public void methodRedefineTest() {
        String code = """
                class Test {
                    method(x: int, t: Test): void {}
                    method(a: int, b: Test): int { return 0; }
                }
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.MethodAlreadyDeclared, new SingleLineTextRange(3, 5, 54, 6))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void methodReturnPathTest() {
        String code = """
                class Class {
                    inc(x: int): int {
                        if (x > 0) {
                            return x + 1;
                        }
                    }
                }
                
                intStorage.add(new Class().inc(5));
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.NotAllPathReturnValue, new MultiLineTextRange(2, 22, 6, 6, 35, 64))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void awaitInConstructorTest() {
        String code = """
                class Class {
                    constructor() {
                        await futures.create();
                    }
                }
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.AwaitInNonAsyncContext, new SingleLineTextRange(3, 9, 42, 5))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void awaitInMethodTest() {
        String code = """
                class Class {
                    method(): void {
                        await futures.create();
                    }
                }
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.AwaitInNonAsyncContext, new SingleLineTextRange(3, 9, 43, 5))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void asyncMethodTest1() {
        String code = """
                class Class {
                    async sum2(): int {
                        return await futures.createInt() + await futures.createInt();
                    }
                }
                
                intStorage.add(await new Class().sum2());
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(0).complete(123);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(1).complete(456);
        Assertions.assertTrue(future.isDone());

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(579));
    }

    @Test
    public void asyncMethodTest2() {
        String code = """
                class Class {
                    f1: int;
                    f2: int;
                    async calc(p1: int, p2: int): int {
                        let m1 = await futures.createInt();
                        let a1 = p1 * this.f1 * m1;
                        let m2 = await futures.createInt();
                        let a2 = p2 * this.f2 * m2;
                        return a1 + a2;
                    }
                }
                
                let c = new Class();
                c.f1 = 4;
                c.f2 = 5;
                intStorage.add(await c.calc(6, 7));
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(0).complete(8);
        Assertions.assertFalse(future.isDone());
        ApiRoot.futures.getInt(1).complete(9);
        Assertions.assertTrue(future.isDone());

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(4 * 6 * 8 + 5 * 7 * 9));
    }

    @Test
    public void arrowConstructorTest() {
        String code = """
            class Class {
                constructor(x: int) = this.x = x;
                x: int;
            }
            
            let c = new Class(12);
            intStorage.add(c.x);
            """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(12));
    }

    @Test
    public void constructorInvalidArgumentsTest() {
        String code = """
            class Class {
                constructor(x: int) {}
            }

            let c = new Class⟦("text")⟧;
            """;

        String candidates = """
                Candidates:
                constructor Class(x: int)""";

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.ConstructorInvalidArguments,
                "Class",
                "string",
                candidates.trim());
    }

    @Test
    public void arrowMethodVoidTest() {
        String code = """
            class Class {
                x: int;
                constructor(x: int) = this.x = x;
                inc(): void = this.x++;
            }
            
            let c = new Class(12);
            c.inc();
            intStorage.add(c.x);
            """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(13));
    }

    @Test
    public void arrowMethodReturnTest() {
        String code = """
            class Class {
                x: int;
                constructor(x: int) = this.x = x;
                sqr(): int = this.x * this.x;
            }
            
            let c = new Class(12);
            intStorage.add(c.sqr());
            """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(144));
    }

    @Test
    public void noThisAccessTest() {
        String code = """
            class Class {
                x: int;
                constructor(value: int) = x = value;
                sqr(): int = x * x;
                inc(): void = x++;
                cubic(): int = sqr() * x;
                overload(): int = x + 2;
                overload(y: int): int = x + y;
                overload(y: int, z: int): int = x * y + z;
                func1(): () => int = overload;
                func2(): int => int = overload;
                func3(): (int, int) => int = overload;
            }
            
            let c = new Class(12);
            c.inc();
            c.inc();
            intStorage.add(c.sqr());
            intStorage.add(c.cubic());
            
            let func1 = c.func1();
            intStorage.add(func1());
            let func2 = c.func2();
            intStorage.add(func2(6));
            let func3 = c.func3();
            intStorage.add(func3(2, 8));
            """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(196, 2744, 16, 20, 36));
    }

    @Test
    public void captureVariablesConstructorTest() {
        String code = """
            class Class {
                func: int => int;
                constructor(factor: int) {
                    let add: int = 8;
                    func = x => x * factor + add;
                }
            }
            
            let c = new Class(5);
            intStorage.add(c.func(4));
            """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(28));
    }

    @Test
    public void captureVariablesMethodTest() {
        String code = """
            class Class {
                func: int => int;
                create(factor: int): void {
                    let add: int = 8;
                    func = x => x * factor + add;
                }
            }
            
            let c = new Class();
            c.create(5);
            intStorage.add(c.func(4));
            """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(28));
    }

    @Test
    public void defaultValueTest() {
        String code = """
                class Class {}
                let c: Class;
                objectStorage.add(c);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertEquals(1, ApiRoot.objectStorage.list.size());
        Assertions.assertNull(ApiRoot.objectStorage.list.getFirst());
    }

    private static void assertVisibility(Member member, int expected) {
        int mask = Modifier.PUBLIC | Modifier.PROTECTED | Modifier.PRIVATE;
        Assertions.assertEquals(expected, member.getModifiers() & mask);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
        public static ObjectStorage objectStorage;
        public static FutureHelper futures;
    }
}