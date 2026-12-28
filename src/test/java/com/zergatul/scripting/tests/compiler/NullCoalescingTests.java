package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.FloatStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class NullCoalescingTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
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
                typealias RuntimeException = Java::java.lang.RuntimeException;
                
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

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static FloatStorage floatStorage;
        public static StringStorage stringStorage;
    }
}