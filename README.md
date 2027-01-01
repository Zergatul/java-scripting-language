Start with the [v2 scripting cheat sheet](cheat-sheet.cs) for examples of the language syntax, Java interop and async code.
It runs as a single self-checking async script with Java interop enabled and requires no Minecraft APIs.
Run `./gradlew test --tests '*CheatSheetTests'` to try it, or browse the [compiler tests](src/test/java/com/zergatul/scripting/tests/compiler) for more examples.

# General Notes
Although this scripting language was designed for Minecraft mod, it doesn't have any dependencies on Minecraft.
The only dependency it has is ASM library (for emitting Java bytecode).
The language itself can be used for something else.

This scripting language allows mod users to create custom scripts, bind them to keys, automate tasks, react to in-game events by using C#/Java-like syntax.
It is lightweight, async-friendly, and designed to interop with Java APIs where needed.

# Short list of supported features
- [Hello World](#hello-world)
- [Basic Types](#basic-types)
    - [string](#string)
- [Variables](#variables)
- [Expressions](#expressions)
    - [`in` operator](#in-operator)
- [Arrays](#arrays)
- [Static Variables](#static-variables)
- [Control Flow](#control-flow)
    - [if/else Statements](#ifelse-statements)
    - [Conditional Expressions](#conditional-expressions)
    - [Loops](#loops)
- [Parsing Strings](#parsing-strings)
- [Functions](#functions)
    - [Simple Functions](#simple-functions)
    - [Lambda Functions](#lambda-functions)
    - [Function as Values](#function-as-values)
    - [Functional Types](#functional-types)
    - [async/await](#asyncawait)
- [Type Check/Cast](#type-checkcast)
- [`is` operator and pattern matching](#is-operator-and-pattern-matching)
- [null](#null)
- [Boxing](#boxing)
- [Reflection](#reflection)
- [Classes](#classes)
- [Extensions](#extensions)
- [Java Interop](#java-interop)
    - [Accessing Private Members](#accessing-private-members)
- [Type Aliases](#type-aliases)
- [Exceptions](#exceptions)
    - [throw expressions](#throw-expressions)
- [Limitations](#limitations)
- [Comparison Table](#comparison-table)

### Hello World
```c#
debug.write("Hello World!");
```

### Basic Types
- `boolean`
- `char`
- `int8` (only use it for Java interop)
- `int16` (only use it for Java interop)
- `int` (synonym: `int32`)
- `long` (synonym: `int64`)
- `float32` (corresponds to `float` in Java, only use it for Java interop)
- `float` (corresponds to `double` in Java, synonym: `float64`)
- `string`

Unsigned integer types are not supported.
Language is not well adapted for using `int8`/`int16`/`float32`. If you can, you should better use `int` and `float` instead.

Arithmetic on two `int8` or two `int16` values produces an `int`. Compound assignment wraps the
result to the signed range of the destination, whether it's a local, a field or an array element.

```ts
let x = (100).toInt8();
let sum = x + x; // int, 200
x += x;          // int8, -56
```

#### string
The built-in `string` type is directly backed by `java.lang.String` on the JVM.
- At runtime, a value of type `string` is a normal Java `java.lang.String` instance.
- The language adds its own conveniences on top of it:
    - Indexer: `s[i]` instead of `s.charAt(i)`
    - Read-only length property: `s.length`
- Because of this, you should treat `string` as the canonical text type in this language.

For `==` and `!=` to compare text by content, both operands must have the script type `string`.
Narrow or cast values of type `Object` or `Java::java.lang.String` to `string` first.

For low-level interop you can still expose the raw Java type, e.g.:
```c#
type JString = Java::java.lang.String;
```

Both `string` and `Java::java.lang.String` share the same underlying Java class. All type checks and casts (`is` / `as`) are based on that underlying Java class, so they are compatible:
```c#
let obj: Java::java.lang.Object = ...;

if (obj is string) {
    // true if obj actually contains a java.lang.String
}

if (obj is JString) {
    // also true in the same case
}

let s1: string = obj as string;
let s2: JString = obj as JString;
```

Use `string` for normal scripting and only use `Java::java.lang.String` (or its alias) when you specifically need to call Java APIs that require an explicit `java.lang.String` type, or you are doing low-level reflection.

### Variables
Use `let name: Type` for an explicit type. For local variables, `let name = expression` infers the type from the initializer.
```c#
let x: int;        // will have value 0 assigned implicitly
let f: float = 11.25;
let s = "qq"; // variable "s" will have "string" type
```

### Expressions
Supported binary operators: `+`, `-`, `*`, `/`, `%`, `&&`, `||`, `==`, `!=`, `<`, `>`, `<=`, `>=`, `&`, `|`, `is`, `as`, `in`

Supported unary operators: `+`, `-`, `!`

#### `in` operator
`in` operator is just a syntactic sugar for `contains` method that returns `boolean` and accepts single argument. You can also declare extension `contains` method and `in` operator will work for this:
```c#
extension(int) {
    contains(value: int): boolean = value.toString() in this.toString();
}

let b1: boolean = 12 in 123; // true, equivalent: "123".contains("12")
let b2: boolean = 34 in 123; // false, equivalent: "123".contains("34")
```

### Arrays
```c#
let array1: int[]; // will have zero length array assigned implicitly
let array2: int[] = new int[5];
let array3 = new int[] { 10, 20, 30, 40, 50 };
let array4 = [1, 2, 3];
let array5 = [];   // not allowed, cannot infer type of array5
let array6: int[] = []; // allowed
let array7: int[][] = new int[][10]; // array of 10 arrays, by default with null values

// array concatenation
let a1: int[] = [1, 2, 3];
let a2: int[] = [7, 8, 9];
let a3: int[] = a1 + a2 + 10; // a3=[1,2,3,7,8,9,10]
```

Array length is **static**, it cannot be resized. "+" operation always creates new array.

With an array target, each item in a collection literal is checked against the
element type. This also applies to nested literals and arguments to functions.
Without a target, all items must have the same type and determine a usable array
element type. For example, `let items: string[] = [null];` is valid, while
`let items = [null];` needs a type annotation.

A literal passed to a `List<string>[]` parameter allocates a Java `List[]`, so
the callee can store different list implementations. Assigning an existing array
or a method result to a wider array type preserves its runtime component class.
For example, storing a `LinkedList` into an `ArrayList[]` throws `ArrayStoreException`.

### Static variables
Static variables should be defined in the beginning of the script, along with functions/classes.
These variables preserve values across multiple script invocations (meaning when mod engine executes script in response to some event).
Imagine below script bound to some key:
```c#
static x1: int;

let x2: int;
x1++;
x2++;
debug.write(x1.toString()); // increases each time you press a key
debug.write(x2.toString()); // always logs 1
```

### Control Flow
#### if/else Statements
```c#
if (api.getCount() > 10) {
    debug.write("OK");
} else {
    debug.write("NOT OK");
}
```

#### Conditional Expressions
```c#
let x: int = 123;
let y: int = x > 100 ? x - 100 : x + 100;
```

#### Loops
```c#
let array = [1, 2, 3];
for (let i = 0; i < array.length; i++) {
    debug.write(i.toString());
}
```

The `foreach` loop works only with arrays. It supports both `foreach (let x in array)` and `foreach (let x: int in array)`.
```c#
let array = [1, 2, 3];
foreach (let x in array) {
    debug.write(x.toString());
}
```

`continue`, `break` statements are supported. `do/while` loops are not supported.

### Parsing Strings
```c#
let x: int;
if (int.tryParse("123", ref x)) {
    // success
    // x is 123 here
} else {
    // fail
}
```

### Functions
#### Simple Functions
Define functions before script statements. Write parameters as `name: Type` or `name: ref Type` for a reference parameter.
```c#
function factorial(value: int): int {
    if (value <= 1) {
        return 1;
    } else {
        return value * factorial(value - 1);
    }
}

debug.write(factorial(10).toString());
```

Omitting the return type means `void`. This applies to functions, class methods and extension methods, including `async` declarations.
For a `void` body, use `=` with a call, `await`, `new`, an assignment, `++`, `--` or `throw`. A call can discard its result.
Conditional calls such as `flag ? start() : stop()` and null guards such as `value ?? throw new Failure()` also work.
A standalone value such as `42` is invalid in a void body.
For a function that returns a value, declare its return type. Write either `= expression;` or a block with `return`.
Use `=>` for function types and lambdas.
```c#
function log(message: string) { debug.write(message); }
function greet() = log("Hello");
function goodbye(): void = log("Goodbye"); // explicit void is also valid
function sum(a: int, b: int): int = a + b;
function createAdder(a: int): int => int = b => a + b;
```

You can call `greet();` on its own. A declaration like `let result = greet();` is invalid because the call produces no value.

Function overloading is supported:
```c#
function max(i1: int, i2: int): int = i1 > i2 ? i1 : i2;
function max(i1: int, i2: int, i3: int): int = max(i1, max(i2, i3));
function max(i1: int, i2: int, i3: int, i4: int): int = max(max(i1, i2), max(i3, i4));
```

#### Lambda Functions
Subscribing to event:
```c#
events.onTickEnd(() => {
    debug.write("Tick: #" + game.getTick());
});
```

Using lambda for filtering:
```c#
inventory.findAndMoveToHotbar(1, (stack) => {
    return stack.item.id == "minecraft:wooden_sword";
});
// or
inventory.findAndMoveToHotbar(1, stack => stack.item.id == "minecraft:wooden_sword");
```

Lambda functions with explicit types are not supported:
```c#
// not supported
inventory.findAndMoveToHotbar(1, (ItemStack stack) => stack.item.id == "minecraft:wooden_sword");
```

#### Function as Values
```c#
function filterSword(stack: ItemStack): boolean {
    return stack.item.id == "minecraft:wooden_sword";
}

inventory.findAndMoveToHotbar(1, filterSword);
```

Class methods can be used as functions:
```c#
class MyClass {
    method(x: int) {
        debug.write((x * x).toString());
    }
}

function test(func: int => void) {
    func(10);
}

let my = new MyClass();
test(my.method); // prints "100", captures "my" variable into closure
```

#### Functional Types
Use `=>` between parameter types and the return type. A single unnamed parameter can omit parentheses.
Parameter names are optional and do not affect type identity.

```ts
type Action = () => void;
type Mapper = int => string;
type NamedMapper = (value: int) => string;
type Compare = (left: int, right: int) => boolean;
```

Arrows associate to the right and array brackets bind more tightly than arrows.
```ts
type Factory = int => int => string;  // returns a mapper
type Apply = (int => string) => string;  // takes a mapper
type Split = string => string[];  // returns an array
type Mappers = (int => string)[];  // array of mappers
```

You can use them as function parameters:
```c#
function run(func: () => void, times: int) {
    for (let i = 0; i < times; i++) {
        func();
    }
}

run(() => debug.write("a"), 3); // writes "a" to debug 3 times
```

As local variables:
```c#
let x: int = 3;
let add3: int => int = a => a + x;

debug.write(add3(5).toString()); // writes 8
```

Functions can be cast to functional type:
```c#
function write(value: string) {
    debug.write(value);
}

let f: string => void = write;
f("example");
```

#### async/await
In async context you can use await statements:
```c#
for (let i = 0; i < 10; i++) {
    await delay.ticks(1);
    ui.systemMessage("Iteration " + i);
}
```

You can declare your own async functions:
```c#
async function loop() {
    for (let i = 0; i < 5; i++) {
        ui.systemMessage(game.getTick().toString());
        await delay.ticks(10);
    }
}

if (api.getSomething()) {
    await loop();
} else {
    ui.systemMessage("no");
}
```

You can call async function without await. In this case function will run in "background":
```c#
async function loop() {
    for (let i = 0; i < 5; i++) {
        ui.systemMessage(game.getTick().toString());
        await delay.ticks(10);
    }
}

loop();
loop();
// 2 loops will run at the same time
```

Async functions can also return any type:
```c#
async function waitForChestAndCountItems(itemId: string): int {
    while (containers.getMenuClass() != "net.minecraft.world.inventory.ChestMenu") {
        await delay.ticks(1);
    }

    let count: int = 0;
    let slots: int = containers.getSlotsSize();
    for (let i = 0; i < slots; i++) {
        let stack = containers.getItemAtSlot(i);
        if (stack.item.id == itemId) {
            count += stack.count;
        }
    }
    return count;
}
```

### Type Check/Cast
The operators `is`, `as` and `#cast` require a value. A `void` call produces no value.
Give a method reference, lambda or empty array literal a type before checking or casting it.

```ts
let doubleIt: int => int = x => x * 2;
let items: int[] = [];
let hasCallback = doubleIt is not null;
let isArray = items is int[];
```

```c#
let x = api.getSomething();
if (x is ItemStack stack) {
    debug.write(stack.item.name);
}
```

This works for basic types like `int`, `string`, for defined classes, and for Java interop types, like `Java::java.lang.Object`.

`as`-expression features:
- if expression result can't be cast to target type, it evaluates as default value:
  ```c#
  let x = 1 as float; // 1 is int, it can't be cast to float, x is set 0.0
  let y = new Java::java.lang.Object() as string; // y is set to null
  ```
- transparently handles value types and their boxed variants:
  ```c#
  type Object = Java::java.lang.Object;
  type Integer = Java::java.lang.Integer;

  function getInt(): Object = 10;

  let a = getInt() as int; // a is 10, unboxed
  let b = 20 as Integer;   // b is 20, boxed
  ```

Use `#cast(<expr>, <type>)` expression for strong check cast. If expression can't be cast to type, `ClassCastException` is thrown.
```c#
type Object = Java::java.lang.Object;
function getInt(): Object = 10;
let x = #cast(getInt(), int); // x is 10
```

### `is` operator and pattern matching
The `is` operator supports basic pattern matching.
```c#
type Object = Java::java.lang.Object;
// ...
let o: Object = func();

// Constant patterns require a matching type and value. Strings match by content.
if (o is null) { /* ... */ }
if (o is not null) { /* ... */ }
if (o is 100) { /* ... */ }
if (o is not 200) { /* ... */ }
if (o is "hello") { /* ... */ }
if (o is not 'a') { /* ... */ }

// type patterns
if (o is int) { /* ... */ }
if (o is string) { /* ... */ }

// declaration pattern
if (o is string str) {
    // Compare strings with == or != inside the branch.
    if (str == "hello") { /* ... */ }
} else {
    // str is out of scope here
}
if (o is not int i) {
    // i is not defined here
} else {
    // i can be used here
}
if (o is not float f) {
    return;
}
// f can be used here
```

A single condition can declare several variables.
```c#
let o1: Object = func1();
let o2: Object = func1();

if (o1 is string str && o2 is int x) {
    // str and x can be used here
}
```

A pattern variable must have a scope in an `if` branch or after an early exit.
You can leave the variable unused. If you only need a boolean, omit the name.

```ts
let result = o1 is string;
check(o1 is string);
check(o1 is string str); // B116 because the call only receives a boolean
if (o1 is string str || o2 is int x) {} // B116 for both names
```

Pattern variables can't be used in the same expression.
```c#
let o1: Object = func1();
// will not work, str is not defined here
if (o1 is string str && str.length > 5) {}
```

### null
It is advised that APIs to be used from scripting language should not return or expect `null`.
This way it should be more beginner-friendly to not get NullReferenceException.
But for Java interop you most likely have to work with `null` a lot.

```c#
let s: string = null;
if (s == null) {
    debug.write("s is null");
}
```

Null-coalescing operator is supported:
```c#
let s1: string = null;
let s2: string = "hello";
let s3: string = s1 ?? s2; // s3 is "hello" here
let s4: string = s1 ?? throw new Java::java.lang.RuntimeException();
```

Both `??` and `??=` evaluate the fallback only when the left value is null, even if
either side contains `await`. With `??=`, the receiver and index are evaluated once,
and a non-null value skips the setter.

The fallback in `??=` follows the same conversion rules as ordinary assignment.
For example, `names ??= new ArrayList<>();` infers `string` when `names` has type
`List<string>`. A raw `List` requires an explicit `#cast`.

With `??`, the destination can supply missing Java type arguments on either side.
Without a destination, the compiler keeps a compatible fallback's own type.
If the operands are incompatible, it tries the left operand's type as the
target for a generic call, diamond constructor or collection literal.

```ts
import java.util.*;

let names: List<string> = null;
let items = names ?? new ArrayList<>(); // List<string>
let rows: List<string>[] = [new ArrayList<>(), Collections::emptyList()];
let saved: List<string>[] = null;
let restored = saved ?? [new ArrayList<>()];
```

### Boxing
The compiler displays boxed Java values as `Boxed<int>`, `Boxed<long>`, etc.
In scripts, use the Java class name, such as `Java::java.lang.Integer`, or import it.
Explicit wrappers keep their Java members and support arithmetic, comparisons
and implicit widening. Built-in operators take precedence over matching extension
operators. Use `x += 1` or `x -= 1` for an `Integer`, since wrappers do not support
postfix `++` or `--`.

```c#
import java.lang.Integer;

let x: Integer = 20;
let y: Integer = 6;
let sum: int = x + y;
let wide: long = x;
let comparison = x.compareTo(y);
x += y;
```

Arithmetic and numeric comparisons unbox the operands. For example, `x == y`
compares integer values even when the objects are distinct. Unboxing `null`
throws `NullPointerException`. Comparing with a literal `null` for equality is safe.
Built-in operators that require unboxing reject a literal `null`, as in `1 + null` or `null < 1`.
A matching extension operator can still accept `null` through a reference parameter.
String concatenation accepts `null`, so `"1" + null` produces `"1null"`.
Widening to another wrapper preserves `null`, so `x ?? 5L` returns `5L` when
`x` is null. A conditional like `flag ? x : 0` keeps the wrapper type and can
return `null` in either branch order.

For example, API method may return `Future<Boxed<boolean>>`, because `Future` type corresponds to `CompletableFuture` under the hood, and it actually has `java.lang.Boolean` as type parameter. But you can write code like this:
```c#
let result: boolean = await game.connect("my.server.example.com");
```

### Reflection
Use `#type(Foo)` for a class name and `#typeof(value)` for a value's runtime type.
A class name alone cannot serve as a value, and a `void` call cannot be passed to `#typeof`.

```c#
let x = "123";
let type = #typeof(x);  // type is instance of Type
debug.write(type.name); // logs "string"
if (type == #type(string)) {
    // compare 2 types
}
```

### Classes
Fields use `name: Type`. Methods omit the top-level `function` keyword. Omit `: void` for methods that return no value.
Classes should be defined in the beginning of the script, before all script statements.
Class can have fields, constructors, methods, operator overloads.
Class without constructors receives implicit parameterless constructor:
```c#
class MyClass {
    x: int;
    y: int;
}

let c = new MyClass();
c.x = 1;
c.y = 2;
debug.write((c.x + c.y).toString());
```

Constructors and methods support a block in braces or a single expression after `=`.
```c#
class MyClass {
    x: int;

    constructor(x: int) {
        this.x = x;
    }
    // or
    // constructor(x: int) = this.x = x;

    getX(): int {
        return x;
    }
    // or
    // getX(): int = x;
    
    inc() {
        x++;
    }
    // or
    // inc() = x++;
}
```

Fields, constructors, and methods can use `public`, `protected`, or `private` visibility. Omitting the modifier remains equivalent to `public`:
```c#
class MyClass {
    private value: int;
    protected constructor(value: int) = this.value = value;
    public getValue(): int = value;
}
```

Async methods supported.

Inheritance supported:
```c#
class BaseClass {
    virtual calc(): int = 12;
}
class ChildClass : BaseClass {
    override calc(): int = base.calc() + 3;
}
```
Using `virtual`/`override` is required for polymorphism. Methods/fields shadowing is not allowed.

You can also extend Java classes:
```c#
class MyList : Java::java.util.Vector {
    add(value: int) = base.add(value);
    get2(index: int): int = base.get(index) as int;
}
class FakeList : Java::java.util.Vector {
    override size(): int = 0;
}
```

For generic Java classes and interfaces, declare the override with the substituted types.
```c#
import java.util.function.Function;

class Upper : Function<string, string> {
    override apply(value: string): string = value.toUpper();
}
let upper: Function<string, string> = new Upper();
let result = upper.apply("hello"); // "HELLO"
```
The compiler generates JVM bridge methods so Java callers reach the same override.
Primitive type arguments use boxed values. For example, implement `Consumer<int>` with
`override accept(value: Java::java.lang.Integer): void` so the method can receive `null`.

Constructor initializers:
```c#
class BaseClass {
    constructor(value: int) {}
}
class ChildClass : BaseClass {
    constructor(a: int, b: int) : base(a + b) {}
    constructor(a: int, b: int, c: int) : this(a, b + c) {}
}
```

Operator overloads:
```c#
class Vec2 {
    x: float;
    y: float;

    constructor(x: float, y: float) {
        this.x = x;
        this.y = y;
    }

    operator [+](vec: Vec2): Vec2 = vec;

    operator [+](left: Vec2, right: Vec2): Vec2 {
        return new Vec2(left.x + right.x, left.y + right.y);
    }

    operator [-](vec: Vec2): Vec2 = new Vec2(-vec.x, -vec.y);

    operator [-](left: Vec2, right: Vec2): Vec2 {
        return new Vec2(left.x - right.x, left.y - right.y);
    }

    operator [==](left: Vec2, right: Vec2): boolean = left.x == right.x && left.y == right.y;
    operator [!=](left: Vec2, right: Vec2): boolean = left.x != right.x || left.y != right.y;
}

let v1 = new Vec2(1, 2);
let v2 = new Vec2(3, 4);
let v3 = v1 + v2;
if (v2 == new Vec2(0, 0)) { /* ... */ }
```

For a compound assignment such as `a += b`, the result of `a + b` must fit back into `a`.
If the overload returns a different, incompatible type, use `let result = a + b;` instead.

Limitations:
- abstract classes not supported
- static members are not supported
- script classes cannot declare type parameters

### Extensions
Extensions should be defined in the beginning of the script, before all script statements.

Extension blocks can have methods inside:

```c#
extension(int) {
    next(): int = this + 1;
    more(x: int): int = this + x;
}

let a: int = (10).next(); // 11
let b: int = a.more(5);   // 16
```

```c#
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

let b1: boolean = 1 in [1, 2, 3]; // true
let b2: boolean = 4 in [1, 2, 3]; // false
```

Extension blocks can have operator overloads inside:

```c#
extension(string) {
    operator [+](str: string): int {
        let value: int;
        if (int.tryParse(str, ref value)) {
            return value;
        } else {
            return int.MIN_VALUE;
        }
    }
}

let s: string = "100";
let x: int = +s;      // 100
```

```c#
extension(string) {
    operator [/](str: string, ch: char): string[] = str.split(ch);
}

let str = "hello world";
let parts = str / ' ';   // ["hello", "world"]
```

### Java Interop
#### Imports
Use `import` before script statements to refer to Java classes by their simple names.

```ts
import java.util.ArrayList;
import java.time.*;
import java.lang.Math;

type Numbers = ArrayList;
let numbers = new Numbers();
numbers.add(Math::abs(-10));
let today: LocalDate = LocalDate.now();
```

A single-class import resolves immediately. A wildcard covers one package and resolves classes as you use them.
There are no implicit imports, including `java.lang.*`.

- An explicit import takes precedence over registered custom types and wildcard imports. Importing two different classes with the same simple name, or declaring a class or alias with that name, is an error.
- Script classes, aliases and registered custom types take precedence over wildcard imports.
- If two wildcard imports match a name, add a single-class import to choose one. To use both, give them distinct aliases such as `type SqlDate = Java::java.sql.Date;`.

Imported classes follow the same Java access policy as fully qualified names. For example, `import java.lang.String;` makes `String` the Java class and leaves the built-in `string` unchanged.
For nested classes, use the binary name, as in `import java.util.Map$Entry;`, then refer to `Entry`.

#### Generic Java APIs
Use explicit type arguments with imported classes, qualified Java names and aliases.

```ts
import java.util.*;

type Scores = Map<string, int>;
let scores: Scores = new HashMap<string, int>();
scores.put("Ada", 42);
let groups = new Java::java.util.ArrayList<Scores>();
groups.add(scores);
let score = groups.get(0).get("Grace");
if (score != null) {
    let next: int = score + 1;
}
```

Use `<>` after a Java class name in a `new` expression to infer its type arguments.
The compiler uses the target type and the constructor arguments.

```ts
import java.util.*;

let names: List<string> = new ArrayList<>();
names.add("Ada");
let copy = new ArrayList<>(names); // ArrayList<string>
let mixed = new ArrayList<>();     // ArrayList<Java::java.lang.Object>
let raw = new ArrayList();         // raw ArrayList
```

An unconstrained type parameter defaults to its first declared bound, usually `Java::java.lang.Object`.
If no single default satisfies all bounds, the compiler keeps the parameter unknown and enforces its bounds.
Omitting the angle brackets keeps the raw type.

Java constructors can declare their own type parameters. The compiler infers them
from the arguments to `new` and `base(...)`, even on a non-generic class. For example,
if `Box<T>` has a constructor `<U extends T> Box(U value)`, then `new Box<string>("abc")`
is valid and `new Box<string>(42)` fails the bound check.
Using the raw class `Box` keeps the constructor parameter types erased.

An async script function returning `int` produces a value assignable to `CompletableFuture<int>`.
An async function returning `void` uses `CompletableFuture<Java::java.lang.Void>`.

A primitive type argument is boxed. `List<int>` stores Java `Integer` values and can contain
`null`. The elements of `List<int[]>` are primitive arrays. Type arguments are invariant,
so a `List<string>` cannot be assigned to a `List<Java::java.lang.Object>`.

The compiler uses type arguments declared by Java APIs. For example, if `api.names()` returns
`List<String>` and `api.scores()` returns `Map<String, Integer>`, the script can use their values directly.

```ts
let names = api.names();
let first = names.get(0).toUpper();
let scores = api.scores();
let score = scores.get(first);
if (score != null) {
    let next: int = score + 1;
    scores.put(first, next);
}
```

Java numeric wrappers stay boxed until an operation requires a primitive.
A missing score can therefore be checked for `null`. Assigning it directly to `int` would throw
`NullPointerException`. A raw Java collection still exposes its erased member types.

#### Generic Java methods
The compiler infers Java method type arguments from the values you pass. It checks
each overload separately, including bounds that depend on the receiver. You can also
supply all method type arguments explicitly.

```ts
import java.util.*;

let names = List::of("Ada", "Grace"); // List<string>
let last = Collections::max(names).toUpper();
let upper = names.stream().map(name => name.toUpper()).toList(); // List<string>
let sizes = names.stream().map(name => name.length).toList(); // List<int>
let scores = Map::of("Ada", 42); // Map<string, int>
let empty: List<int> = Collections::emptyList();
let order = Collections::reverseOrder<string>();
```

Primitive arguments follow the same boxing rules as class type arguments. Inference
also follows arrays, nested generic types and inherited Java interfaces. For example,
passing an `ArrayList<string>` to a method accepting `Collection<T>` supplies `string` for `T`.
Once inferred, the parameter types must match. A raw collection may need an explicit
`#cast` if another argument determines its element type.

Java functional interfaces can redeclare public `Object` methods or inherit the same
operation from multiple parents. For example, `Comparator<string>` accepts a lambda
even though it also declares `equals(Object)`.

```ts
import java.util.*;

let names = new ArrayList<string>(List::of("Grace", "Ada"));
let byLength: Comparator<string> = (a, b) => a.length - b.length;
names.sort(byLength);
```

Once the receiver or other arguments determine a lambda's parameter types, the compiler
uses its expression or block returns to infer the result. In the example above, `name`
is a string, so `name.length` supplies an integer result for `map`. One callback can
also supply the input type of another callback in the same call. When another argument
has already fixed a type, the lambda result must convert to it. For example,
`Objects::requireNonNullElseGet(5L, () => 0)` converts the fallback value to a boxed long.

If a lambda returns an empty factory call or a diamond constructor, the compiler
can infer missing type arguments from the enclosing call's target, another return
or a Java type parameter bound. For example, `toCollection` requires its supplier
to produce a collection of the stream's element type. The result keeps the
concrete collection type returned by the lambda.

```ts
import java.util.*;
import java.util.stream.Collectors;

let empty: Optional<List<string>> = Optional::of("Ada").map(x => List::of());
let names = List::of("Ada", "Grace");
let items = names.stream().collect(Collectors::toCollection(() => new ArrayList<>()));
let first = items.get(0); // items is ArrayList<string>, first is string
```

A declared variable type, assignment destination, return type or array element type
can supply missing type arguments. For example,
`let names: Collection<string> = Collections::emptyList();` infers `string`
through the returned `List<T>`. The target also applies inside parentheses and to
both branches of a conditional. For generic methods, types inferred from arguments
take precedence. For diamond construction, an invariant target fixes the corresponding
class type arguments. For example, a new list targeted as `List<Java::java.lang.Object>`
can copy a collection of strings and then accept other objects.

A parameter type can also supply the target for a nested Java method call or diamond construction.
This works for constructors, script functions and Java methods. Other arguments
can help determine the parameter type of a generic method.

```ts
import java.util.*;

function count(names: List<string>): int = names.size();

let size = count(Collections::emptyList()); // emptyList<string>()
let names = new ArrayList<string>(List::of());
let groups: List<List<string>> = List::of(Collections::emptyList());
```

When only part of a parameter type is known, the compiler can use it to type
a nested callback. For example, a stream of strings supplies the input type
for `groupingBy`. The callback then determines the key type of the resulting map.

```ts
import java.util.*;
import java.util.stream.Collectors;

let names = List::of("Ada", "Grace");
let byLength = names.stream().collect(Collectors::groupingBy(name => name.length));
// byLength has type Map<int, List<string>>
let first = byLength.get(3).get(0); // "Ada"
```

This can give existing variables a narrower type. For example,
`let items = names.stream().collect(Collectors::toList());` now infers
`List<string>`, so `items.add(1)` fails to compile. To store mixed values,
declare `items` as `List<Java::java.lang.Object>` at initialization.

An overload that accepts the original argument takes priority over one that needs
a target for the nested call. If several targets fit equally well, specify the
inner type arguments explicitly. A raw variable keeps its erased type, and a
target does not flow backwards through the receiver in a method chain.
To keep editor feedback responsive, the compiler tries up to 32 different
targets per argument expression. If it reports B115, supply a type argument
on the inner call to narrow the search.

A sibling argument can now narrow a Java method result. For example, in
`api.or(api.value(), "default")` with signatures `<T> T or(T, T)` and
`<T> T value()`, the compiler can infer `string` for both calls. A Java
implementation that returns an incompatible value through an unchecked cast
will throw `ClassCastException`. Use `api.value<Java::java.lang.Object>()`
to request an object explicitly.

For an overloaded Java call, a lambda that already returns a compatible value
takes priority over one that needs the callback's return type for inference.
If multiple overloads still tie after using that return type, specify the type
inside the lambda, for example `() => Collections::emptyList<string>()`.

`null` alone supplies no type information. If only some arguments are known, the
compiler uses the remaining bounds for both parameters and results. With no type
information the method keeps its erased behavior. For example, use
`let empty = Collections::emptyList<int>();` to get a typed list without a declared target.

When Java overloads require the same number of implicit conversions, the compiler
prefers a more specific parameter list. This can change existing calls. For example,
`List::of(new string[] { "a", "b" })` now selects the array overload and produces
two elements. Use `List::of<string[]>(new string[] { "a", "b" })` for a single array element.
If a method reference has multiple overloads after type substitution, give the variable
an explicit function type.

The target function type or Java functional interface also supplies type information
for a generic method reference. A return type alone can be enough, as with
`Collections::emptyList`. A reference passed to `map` can in turn determine the
result type once the stream supplies its input type.

```ts
import java.util.*;
import java.util.function.*;

let one: string => List<string> = Collections::singletonList;
let empty: Supplier<List<int>> = Collections::emptyList;
let rows = List::of("Ada").stream().map(Collections::singletonList).toList();
// rows has type List<List<string>>
```

You can also choose between method references in a call. Both branches must
match the same callback signature. Only the selected branch runs.

```ts
import java.lang.Math;
import java.util.List;

let roundUp = true;
let rounded = List::of(1.2, 2.8).stream().map(roundUp ? Math::ceil : Math::floor).toList();
// rounded contains 2.0 and 3.0
```

Keep the opening `<` next to the method name so `f(a < b, c > (d))` remains a pair of comparisons.

#### Wildcards in Java APIs
Scripts can use wildcard types returned by Java APIs and pass compatible values to Java methods.
The compiler checks each use against the Java declaration.

- With `List<? extends Number>`, a read yields a `Number`. Adding an arbitrary number is unsafe because the list might hold a more specific type.
- With `List<? super Integer>`, you can add an `int`. A read yields an `Object` because other elements might have different types.
- With `List<?>`, you can read elements as `Object`. The only value you can add directly is `null`.

The same rules apply to fields, custom properties, indexers and callbacks. Java collections can still reject a write at runtime, for example when the collection is immutable or disallows nulls.
Use `let` to retain a wildcard type from the API. Scripts cannot yet spell wildcard types in declarations.

#### Fully qualified names
Use `Java::` followed by a fully qualified class name.
Dots belong to the Java name, so use `::` to access static members directly on a Java type.
Named types and aliases support both `.` and `::` for static access.
```ts
type Math = Java::java.lang.Math;

let a = Java::java.lang.Math::abs(-10);
let b = Math::abs(-10);
let c = Math.abs(-10);
```

The prefix `Java::` always starts a Java type. For a script type named `Java`, use `Java.member`.
Use a dot for instance members.

```c#
let table = new Java::java.util.Hashtable();
table.put(false, 100);
table.put(200, true);
table.put("qq", "ww");

debug.write(table.get("qq").toString());  // ww
debug.write(table.get(200).toString());   // true
debug.write(table.get(false).toString()); // 100

// if you need to cast Object to specific type
let obj = table.get("qq"); // type: Java::java.lang.Object
let str = obj as string;   // cast to string
debug.write(str);
```

Public methods inherited from `Object` are callable on reference types, including Java interfaces.
To hide these methods from completion, annotate the Java API class with `@HideObjectMethods`.
The annotation applies to subclasses and keeps explicit overrides visible.
Built-in script types already hide inherited `Object` methods from completion.

For host objects such as `player`, annotate the Java class with `@ScriptApi` to also display
its simple name in diagnostics and editor hints. Subclasses inherit the annotation.
Scripts can use `let p = player;` without gaining a new type name such as `PlayerApi`.
Explicit Java interop still follows the host's usual policy.

#### Accessing Private Members
To write complex scripts you often have to access private members.
Language supports unique syntax to simplify this process:
```ts
type Minecraft = Java::net.minecraft.client.Minecraft;

let mc = Minecraft::#instance; // accessing package-private static field
mc.#rightClickDelay = 0; // modifying private instance field
mc.#handleKeybinds(); // calling private method
```

Any "private" modifier is considered private by this syntax: private, package-private, protected.
This syntax doesn't switch the language into dynamic type mode (like `dynamic` keyword in C#),
every private access/call is validated during compilation.

Use `obj.#member` for private instance members and `Type::#member` for private static members.
Named types also support `Type.#member`. Completion after either private access operator lists only private members.

Accessing private members is only allowed on `Java::...` types.

Under the hood such calls are highly optimized by using `MethodHandle` objects.
Above example compiles to something like this in Java code:

```java
class MethodHandleCache {
  public static final VarHandle instance_var_handle;
  public static final VarHandle rightClickDelay_var_handle;
  public static final MethodHandle handleKeybinding_method_handle;

  static MethodHandleCache() {
    var caller = MethodHandles.lookup();
    var mcPrivateLookup = MethodHandles.privateLookupIn(Minecraft.class, caller);
    instance_var_handle = mcPrivateLookup.findStaticVarHandle(Minecraft.class, "instance", Minecraft.class);
    rightClickDelay_var_handle = mcPrivateLookup.findVarHandle(Minecraft.class, "rightClickDelay", int.class);
    handleKeybinding_method_handle = mcPrivateLookup.findVirtual(Minecraft.class, "handleKeybinds", MethodType.methodType(void.class));
  }
}

class Script {
    public void run() {
        var mc = (Minecraft) MethodHandleCache.instance_var_handle.get();
        MethodHandleCache.rightClickDelay_var_handle.set(mc, 0);
        MethodHandleCache.handleKeybinding_method_handle.invokeExact(mc);
    }
}
```

### Type Aliases
Declare aliases with `type Name = Type;` before script statements. The word `type` can still be used as a variable or member name.
```c#
type str = string;
function log(s: str): void = debug.write(s);

let x1: str = "s1";
log(x1);
let x2: string = "s2";
log(x2);
```

The most useful case for it is Java interop:
```c#
type Minecraft = Java::net.minecraft.client.Minecraft;
type LocalPlayer = Java::net.minecraft.client.player.LocalPlayer;
type ClientLevel = Java::net.minecraft.client.multiplayer.ClientLevel;

let player: LocalPlayer = Minecraft.instance.player;
let level: ClientLevel = Minecraft.instance.level;
```

### Exceptions
3 variants supported:
```c#
try { ... } catch { ... }
try { ... } finally { ... }
try { ... } catch { ... } finally { ... }
```

`catch`-block may have optional variable where it will store `Throwable` instance:
```c#
try {
    (new int[0])[1] = 0;
} catch (e) {
    // e is IndexOutOfRangeException
}
```

Only single `catch`-block supported. You can't filter exceptions by their types, like in Java or C#.

You can rethrow exception from `catch`-block:
```c#
try {
    // ...
} catch (e) {
    // ...
    throw;
}
```

To `throw` exception use `throw` statement:
```c#
type RuntimeException = Java::java.lang.RuntimeException;

throw new RuntimeException();
```

#### throw expressions
In few cases `throw` behaves like expression, and not like statement:
```c#
// in lambda
type RuntimeException = Java::java.lang.RuntimeException;

function log(func: () => int): void = debug.log(func().toString());

log(() => throw new RuntimeException());
```

```c#
// in conditional expression
type RuntimeException = Java::java.lang.RuntimeException;

let b: boolean = api.getSomething();
let value: int = b ? 100 : throw new RuntimeException();
```

```c#
// in null-coalescing expression
type RuntimeException = Java::java.lang.RuntimeException;

let value: string = api.getStr() ?? throw new RuntimeException();
value ??= throw new RuntimeException();
```

### Limitations
- Diamond inference applies only to constructor calls. Wildcard syntax is pending.
- Raw collections can be passed to `List<?>` and similar unbounded Java parameters. Converting a raw collection to a specific element type requires an explicit `#cast`. This checks only the raw Java class at runtime. An incompatible element can fail when read.
- Java erases type arguments. Use raw types for `is` and `as`. You can declare `List<int>[]` but cannot create it with `new` or overload methods solely by type arguments.
- If two overrides need the same erased JVM method to dispatch to different implementations, the compiler reports `B110`.

### Comparison Table
| C#            | Scripting Language |
|---------------|--------------------|
| `var`         | `let`              |
| `(ClassA)x`   | `#cast(x, ClassA)` |
| `x as int`    | `x as int`         |
| `x is ClassA` | `x is ClassA`      |