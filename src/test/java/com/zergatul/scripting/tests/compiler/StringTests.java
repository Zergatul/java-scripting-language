package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compileAsync;

public class StringTests {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.boolStorage = new BoolStorage();
    }

    @Test
    public void initialValueTest() {
        String code = """
                let s: string;
                stringStorage.add(s);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.stringStorage.list,
                List.of(""));
    }

    @Test
    public void initExpressionTest() {
        String code = """
                let s: string = "test" + "123";
                stringStorage.add(s);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.stringStorage.list,
                List.of("test123"));
    }

    @Test
    public void concatTest() {
        String code = """
                stringStorage.add("123" + "789");
                stringStorage.add("123" + '4');
                //
                stringStorage.add("-" + true);
                stringStorage.add("abc" + 123456);
                stringStorage.add("x" + 123.25);
                //
                stringStorage.add(false + "=");
                stringStorage.add(100 + "!");
                stringStorage.add(3.25 + "#");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list,
                List.of(
                        "123789",
                        "1234",
                        "-true",
                        "abc123456",
                        "x123.25",
                        "false=",
                        "100!",
                        "3.25#"));
    }

    @Test
    public void concatNullTest() {
        String code = """
                let missing: string = null;
                stringStorage.add("a" + null);
                stringStorage.add(null + "b");
                stringStorage.add("[" + (null) + ":" + missing + "]");
                let text = "c";
                text += null;
                stringStorage.add(text);
                """;

        compile(ApiRoot.class, code).run();
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("anull", "nullb", "[null:null]", "cnull"));
    }

    @Test
    public void concatNullWithAwaitTest() {
        String code = """
                async function text(): string = "abc";
                stringStorage.add(null + await text());
                stringStorage.add(await text() + null);
                """;

        compileAsync(ApiRoot.class, code).run().join();
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("nullabc", "abcnull"));
    }

    @Test
    public void concatChainTest() {
        String code = """
                class Value {
                    value: int;

                    constructor(value: int) {
                        this.value = value;
                    }

                    override toString(): string {
                        intStorage.add(value);
                        return value.toString();
                    }
                }

                stringStorage.add("[" + new Value(1) + '-' + new Value(2) + 3 + ']');
                stringStorage.add("sum=" + (1 + 2) + ".");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("[1-23]", "sum=3."));
        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2));
    }

    @Test
    public void longConcatChainTest() {
        String expression = String.join(" + ", Collections.nCopies(250, "\"x\""));
        Runnable program = compile(ApiRoot.class, "stringStorage.add(" + expression + ");");
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("x".repeat(250)));
    }

    @Test
    public void lengthTest() {
        String code = """
                let s1: string = "123456789";
                intStorage.add(s1.length);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(9));
    }

    @Test
    public void equalsOperatorTest() {
        String code = """
                boolStorage.add("abcd" == "abcd");
                boolStorage.add("ab" + "cd" == "a" + "bcd");
                boolStorage.add("abcd" == "abcde");
                boolStorage.add("abcde" == "abcde" + "q");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true, true, false, false));
    }

    @Test
    public void notEqualsOperatorTest() {
        String code = """
                boolStorage.add("abcd" != "abcd");
                boolStorage.add("ab" + "cd" != "a" + "bcd");
                boolStorage.add("abcd" != "abcde");
                boolStorage.add("abcde" != "abcde" + "q");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(false, false, true, true));
    }

    @Test
    public void characterIndexerTest() {
        String code = """
                let s: string = "abc";
                intStorage.add(s[0]);
                intStorage.add(s[1]);
                intStorage.add(s[2]);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(97, 98, 99));
    }

    @Test
    public void substringTest() {
        String code = """
                stringStorage.add("0123456789".substring(0));
                stringStorage.add("0123456789".substring(3));
                stringStorage.add("0123456789".substring(2, 4));
                stringStorage.add("0123456789".substring(4, 8));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list,
                List.of("0123456789", "3456789", "23", "4567"));
    }

    @Test
    public void containsTest() {
        String code = """
                boolStorage.add("banana".contains("ana"));
                boolStorage.add("banana".contains("anab"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true, false));
    }

    @Test
    public void indexOfTest() {
        String code = """
                intStorage.add("banana".indexOf("ana"));
                intStorage.add("banana".indexOf("anab"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, -1));
    }

    @Test
    public void startsWithTest() {
        String code = """
                boolStorage.add("banana".startsWith("bana"));
                boolStorage.add("banana".startsWith("anan"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true, false));
    }

    @Test
    public void endsWithTest() {
        String code = """
                boolStorage.add("banana".endsWith("bana"));
                boolStorage.add("banana".endsWith("nana"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(false, true));
    }

    @Test
    public void toLowerTest() {
        String code = """
                stringStorage.add("aBcDeF".toLower());
                stringStorage.add("Їжак".toLower());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("abcdef", "їжак"));
    }

    @Test
    public void toUpperTest() {
        String code = """
                stringStorage.add("aBcDeF".toUpper());
                stringStorage.add("Їжак".toUpper());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("ABCDEF", "ЇЖАК"));
    }

    @Test
    public void matches1Test() {
        String code = """
                boolStorage.add("banana".matches("an.na"));
                boolStorage.add("banana".matches("an..na"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true, false));
    }

    @Test
    public void matches2Test() {
        String code = """
                boolStorage.add("BANANA".matches("an.na", 0x00));
                boolStorage.add("BANANA".matches("an.na", 0x02));
                boolStorage.add("BANANA".matches("an..na", 0x02));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(false, true, false));
    }

    @Test
    public void getMatches1Test() {
        String code = """
                let matches: string[] = "[1022] Log message.".getMatches("\\\\[(.+)\\\\]\\\\s+(.+)");
                intStorage.add(matches.length);
                foreach (let s: string in matches) stringStorage.add(s);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(3));
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("[1022] Log message.", "1022", "Log message."));
    }

    @Test
    public void getMatches2Test() {
        String code = """
                let matches: string[] = "BANANA".getMatches("(an)", 0);
                intStorage.add(matches.length);
                foreach (let s: string in matches) stringStorage.add(s);
                
                matches = "BANANA".getMatches("(an)", 0x02);
                intStorage.add(matches.length);
                foreach (let s: string in matches) stringStorage.add(s);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0, 2));
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("AN", "AN"));
    }

    @Test
    public void replaceTest() {
        String code = """
                stringStorage.add("aaa".replace("aa", "b"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("ba"));
    }

    @Test
    public void splitTest() {
        String code = """
                foreach (let part in "aa bbb cccc".split(" ")) {
                    stringStorage.add(part);
                }
                foreach (let part in "qwe abc ".split(' ')) {
                    stringStorage.add(part);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("aa", "bbb", "cccc", "qwe", "abc", ""));
    }

    @Test
    public void regexSplitTest() {
        String code = """
                foreach (let part in "aa  bb   cc".regexSplit("\\\\s+")) {
                    stringStorage.add(part);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("aa", "bb", "cc"));
    }

    public static class ApiRoot {
        public static StringStorage stringStorage;
        public static IntStorage intStorage;
        public static BoolStorage boolStorage;
    }
}