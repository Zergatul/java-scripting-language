package com.zergatul.scripting.tests.migration;

import com.zergatul.scripting.migration.ScriptMigrator;
import com.zergatul.scripting.migration.legacy.parser.ParserErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static org.junit.jupiter.api.Assertions.*;

public class DeclarationMigrationTests {

    @Test
    public void variablesAndLoopsTest() {
        check("""
                static int total = 1;
                static int count;
                int[] values = [2, 3];
                int result;
                for (int i = 0 /* start */; i < values.length; i++) {
                    total += values[i];
                }
                foreach (int item in values) total += item;
                foreach (let item in values) count++;
                let offset = 10;
                result = total + offset;
                ints.add(result);
                ints.add(count);
                """, """
                static total: int = 1;
                static count: int;
                let values: int[] = [2, 3];
                let result: int;
                for (let i: int = 0 /* start */; i < values.length; i++) {
                    total += values[i];
                }
                foreach (let item: int in values) total += item;
                foreach (let item in values) count++;
                let offset = 10;
                result = total + offset;
                ints.add(result);
                ints.add(count);
                """, 21, 2);
    }

    @Test
    public void functionsAndLambdasTest() {
        check("""
                fn<int => int> add(int n) => x => x + n;
                void update(ref int value, fn<int => int> mapper) => value = mapper(value);
                async void run() { int local = 1; }
                int n = 4;
                fn<int => int> doubleIt = x => { int y = x * 2; return y; };
                update(ref n, doubleIt);
                update(ref n, add(3));
                ints.add(n);
                """, """
                function add(n: int): int => int = x => x + n;
                function update(value: ref int, mapper: int => int): void = value = mapper(value);
                async function run(): void { let local: int = 1; }
                let n: int = 4;
                let doubleIt: int => int = x => { let y: int = x * 2; return y; };
                update(ref n, doubleIt);
                update(ref n, add(3));
                ints.add(n);
                """, 11);
    }

    @Test
    public void conditionalVoidBodyTest() {
        check("""
                void log(boolean flag) => flag ? ints.add(1) : ints.add(2);
                log(true);
                log(false);
                """, """
                function log(flag: boolean): void = flag ? ints.add(1) : ints.add(2);
                log(true);
                log(false);
                """, 1, 2);
    }

    @Test
    public void membersAndOperatorsTest() {
        check("""
                class Box {
                    private int value;
                    constructor(int n) => value = n;
                    constructor(int a, int b) : this(a + b) {}
                    public int get() => value;
                    operator [+] Box(Box a, Box b) => new Box(a.get(), b.get());
                }
                extension (int) {
                    int plus(int other) => this + other;
                }
                Box sum = new Box(2) + new Box(3);
                ints.add(sum.get().plus(4));
                """, """
                class Box {
                    private value: int;
                    constructor(n: int) = value = n;
                    constructor(a: int, b: int) : this(a + b) {}
                    public get(): int = value;
                    operator [+] (a: Box, b: Box): Box = new Box(a.get(), b.get());
                }
                extension (int) {
                    plus(other: int): int = this + other;
                }
                let sum: Box = new Box(2) + new Box(3);
                ints.add(sum.get().plus(4));
                """, 9);
    }

    @Test
    public void inheritedMethodAndFunctionFieldTest() {
        check("""
                class Base {
                    protected fn<int => int> mapper;
                    constructor(fn<int => int> f) => mapper = f;
                    virtual fn<int => int> get() => mapper;
                }
                class Derived : Base {
                    constructor(int n) : base(x => x + n) {}
                    override fn<int => int> get() => base.get();
                }
                Base instance = new Derived(5);
                ints.add(instance.get()(10));
                """, """
                class Base {
                    protected mapper: int => int;
                    constructor(f: int => int) = mapper = f;
                    virtual get(): int => int = mapper;
                }
                class Derived : Base {
                    constructor(n: int) : base(x => x + n) {}
                    override get(): int => int = base.get();
                }
                let instance: Base = new Derived(5);
                ints.add(instance.get()(10));
                """, 15);
    }

    @Test
    public void movedTypesAndTriviaTest() {
        check("""
                // Java types and nested function types
                Java<java.util.ArrayList>make() => new Java<java.util.ArrayList>();
                int /* result */ size(Java<java.util.ArrayList> /* input */ list) => list.size();
                fn<fn<int => int> => int>apply = f => f(2);
                fn<int => int>[]ops = new fn<int => int>[] { x => x + 1 };
                Java<java.util.ArrayList> list = make(); // keep
                list.add(apply(ops[0]));
                ints.add(size(list));
                """.replace("\n", "\r\n"), """
                // Java types and nested function types
                function make(): Java::java.util.ArrayList = new Java::java.util.ArrayList();
                function /* result */ size(list: /* input */ Java::java.util.ArrayList): int = list.size();
                let apply: (int => int) => int = f => f(2);
                let ops: (int => int)[] = new (int => int)[] { x => x + 1 };
                let list: Java::java.util.ArrayList = make(); // keep
                list.add(apply(ops[0]));
                ints.add(size(list));
                """.replace("\n", "\r\n"), 1);
    }

    @Test
    public void missingTryBlockTest() {
        String code = "try int x = 1;";
        var result = ScriptMigrator.migrate(code);
        assertFalse(result.isSuccess());
        assertEquals(code, result.code());
        var error = result.diagnostics().getFirst();
        assertEquals(ParserErrors.OpenCurlyBracketExpected.code(), error.code);
        assertEquals("int", error.range.extract(code));
    }

    @Test
    public void missingStaticNameTest() {
        String code = "static int;";
        var result = ScriptMigrator.migrate(code);
        assertFalse(result.isSuccess());
        assertEquals(code, result.code());
        assertEquals(ParserErrors.IdentifierExpected.code(), result.diagnostics().getFirst().code);
    }

    private void check(String legacy, String expected, Integer... values) {
        var result = ScriptMigrator.migrate(legacy);
        assertTrue(result.isSuccess(), () -> result.diagnostics().toString());
        assertEquals(expected, result.code());
        Root.ints = new IntStorage();
        compile(Root.class, result.code()).run();
        assertEquals(List.of(values), Root.ints.list);
    }

    public static class Root {
        public static IntStorage ints;
    }
}