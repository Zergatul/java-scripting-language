// SCRIPTING LANGUAGE v2  |  Executable cheat sheet
//
// Run as a complete async script with Java interop enabled. No Minecraft API needed.
// Each example checks its own result. A successful run produces no output.
// The entry point is at the bottom. Put imports first, then declarations, then statements.
//
// 01 Imports and aliases     05 Functions and lambdas    09 Java and generics
// 02 Numbers and operators   06 Null, patterns, casts    10 Exceptions
// 03 Strings and ref         07 Classes and inheritance  11 Async and await
// 04 Arrays and loops        08 Operators and extensions 12 Entry point
//
// Quick rules for writing scripts
//   let name: Type = value;       Local types can be inferred.
//   function f(x: int): int = x;  Use = for an expression body. Methods omit function.
//   function run() = work();      Omitted return type means void. A call's result is discarded.
//   let f: int => int = x => x;   Use => for function types and lambdas.
//   Type::member                  Named types also accept Type.member. Use object.member for instances.
//   Java::java.lang.Math::abs(-1) Fully qualified Java call.
//   Use spaces around comparisons. A name immediately followed by < can start a generic call.
//   Use let for locals, i++ to increment and + to join strings. No var, ++i or interpolation.
//   Use if/else and for, foreach or while. There is no switch, do/while, XOR or shift operator.

// 01  Imports and type aliases
// No implicit Java imports. A wildcard covers one package. Use $ for nested classes.
import java.lang.Double;
import java.lang.IllegalArgumentException;
import java.lang.IllegalStateException;
import java.lang.Integer;
import java.lang.Math;
import java.lang.Object;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

type Text = Java::java.lang.String;
type Scores = Map<string, int>;
type Entry = Java::java.util.Map$Entry<string, int>;
type Predicate = int => boolean;
type Combine = (left: int, right: int) => int;  // parameter names are optional
type Action = () => void;

// Static variables keep their values across calls to the same compiled script.
// Functions can read static variables. Top-level let variables are local to the
// entry point, where lambdas can capture them.
static runs: int = 0;

function check(ok: boolean, topic: string): void {
    if (!ok) {
        throw new IllegalStateException(topic);
    }
}

// 02  Variables, numbers and operators
function basics() {
    let count = 3;                    // inferred int
    let total: int;                   // defaults to 0
    let enabled: boolean = true;
    let letter: char = 'A';
    let mask = 0x0F;
    let ticks: long = 5000L;
    let ratio: float = 7.0 / 2;       // float is Java double
    // #cast checks the runtime type. For numeric conversions, choose how to round.
    let boxedRatio: Double = ratio;
    let truncated: int = boxedRatio.intValue();
    let rounded: int = Math::toIntExact(Math::round(ratio));

    // int32, int64 and float64 are synonyms for int, long and float.
    // Java APIs sometimes need narrower types.
    let small: int8 = count.toInt8();
    let medium: int16 = count.toInt16();
    let single: float32 = count;
    let wide: int64 = count;

    total += count * 4;
    total -= 2;
    total++;
    total--;
    let even = total % 2 == 0;
    let label = enabled && even ? "active" : "idle";
    check(!enabled || label == "active", "boolean logic");
    check(7 / 2 == 3 && ratio == 3.5, "integer and floating-point division");
    check(truncated == 3 && rounded == 4, "truncation and rounding");
    check((mask & 3) == 3 && (mask | 16) == 31, "bitwise operators");
    check(letter == 'A' && ticks > wide, "characters and longs");
    check(small == 3 && medium == 3 && single == 3, "narrower numbers");

    // Arithmetic produces int. Compound assignment wraps to the width of int8 or int16.
    let x = (100).toInt8();
    let sum = x + x;
    x += x;
    check(sum == 200 && x == -56, "narrow integer overflow");
}

// 03  Strings, parsing and ref parameters
function increment(value: ref int) = value++;

function strings() {
    let word: string = "stone";
    let first = word[0];
    let line = "item: \"" + word + "\"\n";
    check(first == 's' && word.length == 5, "index and length");
    check(word.substring(1, 4) == "ton" && "one" in word, "substring and contains");
    check(line.startsWith("item") && word.toUpper() == "STONE", "string methods");

    let number: int;
    if (int.tryParse("41", ref number)) {
        increment(ref number);
    } else {
        throw new IllegalArgumentException("Expected an integer");
    }
    check(number.toString() == "42", "ref writes back to the caller");
}

// 04  Arrays and loops
function arrays() {
    let values = [1, 2, 3];
    let empty: int[] = [];            // an empty literal needs an element type
    let slots = new int[3];
    let more = new int[] { 4, 5 };
    let all = values + more + 6;      // allocates a new array
    let grid: int[][] = [[1, 2], [3, 4]];
    let rows = new int[][2];          // two initially null rows
    rows[0] = values;

    for (let i = 0; i < values.length; i++) {
        slots[i] = values[i] * 2;
    }

    // foreach only iterates arrays. The explicit : int is optional.
    let sum = 0;
    foreach (let n: int in all) {
        if (n == 2) continue;
        if (n > 4) break;
        sum += n;
    }

    let remaining = 3;
    while (remaining > 0) {
        remaining--;
    }
    check(sum == 8 && remaining == 0, "loop control");
    check(grid[1][0] == 3 && slots[2] == 6, "array indexing");
    check(empty.length == 0 && rows[0].length == 3 && all.length == 6, "array lengths");
}

// 05  Overloads, function values, closures and method references
// Functions require all arguments. Lambda parameters take their types from the target.
function add(a: int, b: int): int = a + b;
function add(a: int, b: int, c: int): int = add(a, b) + c;
function makeAdder(amount: int): int => int = value => value + amount;

function firstMatch(values: int[], accepts: Predicate): int {
    foreach (let value in values) {
        if (accepts(value)) return value;
    }
    return -1;
}

function callbacks() {
    let combine: Combine = add;       // the target type selects the overload
    let doubleIt: int => int = x => x * 2;
    let factory: int => int => int = makeAdder; // returns an int => int function
    let next = factory(1);
    let operations: (int => int)[] = [doubleIt, next];
    let sum: (int, int) => int = (x, y) => { return x + y; };
    let calls = 0;
    let record: Action = () => { calls++; };
    record();
    record();

    let upper = "ore".toUpper;       // bound to this string
    let absolute: int => int = Java::java.lang.Math::abs;
    check(upper() == "ORE" && absolute(-4) == 4, "method references");
    check(operations[0](next(2)) == 6 && calls == 2, "closures");
    check(sum(1, 2) == combine(1, 2) && add(1, 2, 3) == 6, "overloads");
    check(firstMatch([2, 5, 8], n => n > 3) == 5, "lambda argument");
}

// 06  Null, type tests, casts and type metadata
function textLength(value: Object): int {
    if (value is not string text) return 0;
    return text.length;               // the guard above established the type
}

function typesAndNulls() {
    let missing: string = null;
    let fallback = missing ?? "unknown";
    missing ??= "default";            // evaluates the right side only if null
    check(fallback == "unknown" && missing == "default", "null fallback");

    let prefix = "or";
    let value: Object = prefix + "e";
    // For == to compare contents, both sides must be script strings.
    // Narrow or cast Object and Java String values to string first.
    // Use the pattern variable in the branch. It isn't in scope on the right of &&.
    if (value is string text) {
        check(text == "ore", "pattern variable");
    }
    // Parenthesize constant patterns in larger expressions.
    check((value is not null) && (textLength(value) is 3), "constant patterns");
    check(textLength(value) == 3 && textLength(null) == 0, "early return");

    let absent = value as ArrayList;  // failed reference cast gives null
    let known = #cast(value, string); // explicit cast can throw
    check((value is "ore") && (known[0] is 'o'), "string and character patterns");
    let javaText = value as Text;     // same JVM class, Java methods
    check((absent is null) && known.length == javaText.length(), "casts");
    check(#cast(javaText, string) == "ore", "Java string contents");
    check(#typeof(value) == #type(string), "runtime type of an Object");
    check(#type(int).name == "int", "type name");
}

// 07  Classes, constructors, visibility and inheritance
// Members default to public. Without a constructor, a class gets a no-argument one.
// Initialize fields in constructors. Script classes have no static members.
class Counter {
    private value: int;
    protected step: int;

    constructor(start: int) : this(start, 1) {}
    constructor(start: int, step: int) {
        this.value = start;
        this.step = step;
    }

    public current(): int = value;
    virtual advance() { value += step; }
}

class DoubleCounter : Counter {
    constructor(start: int) : base(start) {}
    override advance() {
        base.advance();
        base.advance();
    }
}

// 08  Operator overloads and extensions
class Point {
    x: int;
    y: int;

    constructor(x: int, y: int) {
        this.x = x;
        this.y = y;
    }

    operator [+](a: Point, b: Point): Point = new Point(a.x + b.x, a.y + b.y);
    operator [-](p: Point): Point = new Point(-p.x, -p.y);
}

extension(int) {
    squared(): int = this * this;
}

extension(string) {
    operator [/](text: string, separator: char): string[] = text.split(separator);
}

// The in operator looks for a boolean contains method.
extension(int[]) {
    contains(item: int): boolean {
        foreach (let n in this) {
            if (n == item) return true;
        }
        return false;
    }
}

function objects() {
    let counter: Counter = new DoubleCounter(10);
    counter.advance();
    check(counter.current() == 12, "virtual dispatch");
    let p = new Point(4, 6) + -new Point(1, 2);
    check(p.x.squared() + p.y.squared() == 25, "operators and extensions");
    let parts = "oak,ash" / ',';
    check(parts[1] == "ash", "extension operator");
    check(3 in [1, 2, 3], "extension contains");
}

// 09  Java interop, generics and boxing
// Generic arguments are supported on Java types and methods. Script classes
// and functions cannot declare their own type parameters.
class Uppercase : Function<string, string> {
    override apply(value: string): string = value.toUpper();
}

function collections() {
    let names: List<string> = new ArrayList<>();  // <> infers from the target
    names.add("oak");
    names.add("ash");
    let copy = new ArrayList<string>(names);
    let first = copy.get(0);
    check(first.length == 3 && copy.size() == 2, "typed Java list");
    check(names.toString() == "[oak, ash]", "Object methods on interfaces");
    let letters = 0;
    for (let i = 0; i < names.size(); i++) {
        letters += names.get(i).length;
    }
    check(letters == 6, "iterating a Java list");

    // Java varargs take one array. Generic method arguments go after the name.
    let colors = Arrays::asList(["red", "blue"]);
    let none = Collections::emptyList<string>();
    let inferred = Collections::singletonList("only");
    check(colors.size() == 2 && none.isEmpty() && inferred.get(0) == "only", "factories");
    let rows: List<List<string>> = new ArrayList<>();
    rows.add(Collections::emptyList()); // the parameter type supplies the element type
    check(rows.get(0).isEmpty(), "nested generic types");

    // Java generic arguments box primitives. A missing key can still return null.
    let scores: Scores = new HashMap<>();
    scores.put("Ada", 40);
    let score = scores.get("Ada");
    let bonus = scores.get("missing") ?? 2;
    check(score != null && score + bonus == 42, "boxed arithmetic");
    let entry: Entry = scores.entrySet().iterator().next();
    check(entry.getKey() == "Ada", "nested Java class");
    let boxed: Integer = 7;
    let unboxed: int = boxed;          // unboxing null throws
    check(unboxed == 7, "unboxing");

    // Java functional interfaces accept lambdas, method references and script objects.
    // Use let for Java wildcard return types. Wildcards have no script syntax.
    let mapper: Function<string, string> = new Uppercase();
    let selected = names.stream()
        .filter(name => name.startsWith("o"))
        .map(mapper)
        .collect(Collectors::toList());
    check(selected.get(0) == "OAK", "stream pipeline");

    // A raw collection needs an explicit cast to recover its element type.
    // The JVM can check the class, but cannot verify every element's type.
    let raw = new ArrayList();
    raw.add("safe");
    let typed = #cast(raw, List<string>);
    check(typed.get(0).length == 4, "raw Java list");
}

// Non-public Java access depends on the host policy and Java module permissions.
// Given a Java class Settings, these are the static and instance forms.
// let settings = Settings::#instance;
// settings.#reload();

// 10  Exceptions and throw expressions
// A try block accepts one catch. Omit (error) if you don't need the exception.
function required(value: string): string =
    value ?? throw new IllegalArgumentException("missing name");

function exceptions() {
    let caught = false;
    let cleaned = false;
    try {
        required(null);
    } catch (error) {
        if (error is not IllegalArgumentException) throw; // rethrow
        caught = true;
    } finally {
        cleaned = true;
    }
    check(caught && cleaned && required("Ada") == "Ada", "exception handling");
}

// 11  Async functions and futures
// An async function declares the result type. Calling it produces a future.
// Lambdas can call async functions but cannot use await in their bodies.
class Source {
    async loadCount(): int = 21;
}

async function asyncExample() {
    let source = new Source();
    let pending = source.loadCount();
    let count = await pending;
    check(count * 2 == 42, "await a future");
}

// 12  Entry point. Top-level await requires an async host.
basics();
strings();
arrays();
callbacks();
typesAndNulls();
objects();
collections();
exceptions();
await asyncExample();
runs++;
