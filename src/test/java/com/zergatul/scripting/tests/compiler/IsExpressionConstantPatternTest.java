package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;

public class IsExpressionConstantPatternTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
    }

    @Test
    public void nullTest() {
        String code = """
                let str1: string = null;
                boolStorage.add(str1 is null);
                boolStorage.add(str1 is not null);
                boolStorage.add(str1 is not not null);
                boolStorage.add(str1 is not not not null);
                let str2: string;
                boolStorage.add(str2 is null);
                boolStorage.add(str2 is not null);
                boolStorage.add(str2 is not not null);
                boolStorage.add(str2 is not not not null);
                let x: int;
                boolStorage.add(x is null);
                boolStorage.add(x is not null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(
                        true, false, true, false,
                        false, true, false, true,
                        false, true));
    }

    @Test
    public void boolLiteralTest() {
        String code = """
                type Object = Java::java.lang.Object;
                type Boolean = Java::java.lang.Boolean;
                
                let b1 = false;
                boolStorage.add(b1 is false);
                boolStorage.add(b1 is not false);
                boolStorage.add(b1 is not not false);
                boolStorage.add(b1 is true);
                boolStorage.add(b1 is not true);
                boolStorage.add(b1 is not not true);
                let b2 = true;
                boolStorage.add(b2 is false);
                boolStorage.add(b2 is not false);
                boolStorage.add(b2 is not not false);
                boolStorage.add(b2 is true);
                boolStorage.add(b2 is not true);
                boolStorage.add(b2 is not not true);
                let str = "";
                boolStorage.add(str is false);
                boolStorage.add(str is not false);
                boolStorage.add(str is true);
                boolStorage.add(str is not true);
                let boxed1: Object = Boolean.FALSE;
                boolStorage.add(boxed1 is false);
                boolStorage.add(boxed1 is true);
                let boxed2: Object = Boolean.TRUE;
                boolStorage.add(boxed2 is false);
                boolStorage.add(boxed2 is true);
                let obj: Object = null;
                boolStorage.add(obj is false);
                boolStorage.add(obj is true);
                let x: int = 1;
                boolStorage.add(x is false);
                boolStorage.add(x is true);
                boolStorage.add(x is not false);
                boolStorage.add(x is not true);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(
                        true, false, true, false, true, false,
                        false, true, false, true, false, true,
                        false, true, false, true,
                        true, false,
                        false, true,
                        false, false,
                        false, false, true, true));
    }

    @Test
    public void int32LiteralTest() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let i1: int = 100;
                boolStorage.add(i1 is 100);
                boolStorage.add(i1 is not 99);
                boolStorage.add(i1 is not 100);
                
                let str: string = "";
                boolStorage.add(str is 100);
                boolStorage.add(str is not 100);
                
                let boxed: Object = 50;
                boolStorage.add(boxed is 50);
                boolStorage.add(boxed is not 49);
                boolStorage.add(boxed is not 50);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(
                        true, true, false,
                        false, true,
                        true, true, false));
    }

    @Test
    public void int64LiteralTest() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let i1: long = 100;
                boolStorage.add(i1 is 100L);
                boolStorage.add(i1 is not 99L);
                boolStorage.add(i1 is not 100L);
                
                let str: string = "";
                boolStorage.add(str is 100L);
                boolStorage.add(str is not 100L);
                
                let boxed: Object = 50L;
                boolStorage.add(boxed is 50L);
                boolStorage.add(boxed is not 49L);
                boolStorage.add(boxed is not 50L);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(
                        true, true, false,
                        false, true,
                        true, true, false));
    }

    @Test
    public void float64LiteralTest() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let f1: float = 100;
                boolStorage.add(f1 is 100.0);
                boolStorage.add(f1 is not 99.0);
                boolStorage.add(f1 is not 100.0);
                
                let str: string = "";
                boolStorage.add(str is 100.0);
                boolStorage.add(str is not 100.0);
                
                let boxed: Object = 50.0;
                boolStorage.add(boxed is 50.0);
                boolStorage.add(boxed is not 49.0);
                boolStorage.add(boxed is not 50.0);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(
                        true, true, false,
                        false, true,
                        true, true, false));
    }

    @Test
    public void stringLiteralTest() {
        String code = """
                import java.lang.Object;
                import java.lang.String;

                let prefix = "or";
                let text = prefix + "e";
                let value: Object = text;
                let javaText = value as String;
                let missing: string = null;
                boolStorage.add(text is "ore");
                boolStorage.add(value is "ore");
                boolStorage.add(value is not "ore");
                boolStorage.add(javaText is "ore");
                boolStorage.add(javaText is not "stone");
                boolStorage.add(missing is "ore");
                boolStorage.add(missing is not "ore");
                boolStorage.add(1L is "1");
                boolStorage.add('a' is "a");
                """;

        compile(ApiRoot.class, code).run();
        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(
                true, true, false, true, true, false, true, false, false));
    }

    @Test
    public void charLiteralTest() {
        String code = """
                import java.lang.Object;
                import java.lang.Character;

                let letter = 'a';
                let boxed: Object = 'ї';
                let missing: Character = null;
                boolStorage.add(letter is 'a');
                boolStorage.add(letter is not 'a');
                boolStorage.add(letter is not 'b');
                boolStorage.add(boxed is 'ї');
                boolStorage.add(boxed is not 'ї');
                boolStorage.add(missing is 'a');
                boolStorage.add(missing is not 'a');
                boolStorage.add(97 is 'a');
                boolStorage.add("a" is 'a');
                """;

        compile(ApiRoot.class, code).run();
        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(
                true, false, true, true, false, false, true, false, false));
    }

    @Test
    public void mixedNumericLiteralTypesTest() {
        String code = """
                function read(): long {
                    intStorage.add(1);
                    return 1L;
                }

                boolStorage.add(1 is 1L);
                boolStorage.add(1 is not 1.0);
                boolStorage.add(read() is 1);
                boolStorage.add(1.0 is not 1L);
                """;

        compile(ApiRoot.class, code).run();
        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(false, true, false, true));
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1));
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
    }
}