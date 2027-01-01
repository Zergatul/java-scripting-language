package com.zergatul.scripting.binding;

import com.zergatul.scripting.ErrorCode;

public class BinderErrors {
    public static final ErrorCode CannotImplicitlyConvert = new ErrorCode("B001", "Cannot implicitly convert type '%s' to '%s'");
    public static final ErrorCode UnaryOperatorNotDefined = new ErrorCode("B002", "Operator '%s' cannot be applied to operand of type '%s'");
    public static final ErrorCode BinaryOperatorNotDefined = new ErrorCode("B003", "Operator '%s' cannot be applied to operands of type '%s' and '%s'");
    public static final ErrorCode IntegerConstantTooSmall = new ErrorCode("B004", "Integer constant is too small");
    public static final ErrorCode IntegerConstantTooLarge = new ErrorCode("B005", "Integer constant is too large");
    public static final ErrorCode CannotDetermineConditionalExpressionType = new ErrorCode("B006", "Type of conditional expression cannot be determined because there is no implicit conversion between '%s' and '%s'");
    public static final ErrorCode CannotApplyIndex = new ErrorCode("B007", "Cannot apply indexing with [] to an expression of type '%s'");
    public static final ErrorCode SymbolAlreadyDeclared = new ErrorCode("B008", "A symbol named '%s' is already defined in this or one of the parent scopes");
    public static final ErrorCode NameDoesNotExist = new ErrorCode("B009", "The name '%s' does not exist in the current context");
    public static final ErrorCode MemberDoesNotExist = new ErrorCode("B010", "'%s' does not contain a definition for '%s'");
    public static final ErrorCode NonInvocableMember = new ErrorCode("B012", "Non-invocable member '%s.%s' cannot be used like a method");
    public static final ErrorCode NoOverloadedMethods = new ErrorCode("B013", "No overload for method '%s' takes %d arguments\n%s");
    public static final ErrorCode NoOverloadedConstructors = new ErrorCode("B011", "No overload for constructor '%s' takes %d arguments\n%s");
    public static final ErrorCode FunctionArgumentCountMismatch = new ErrorCode("B014", "Function '%s' expects %d arguments\n%s");
    public static final ErrorCode InvalidFloatConstant = new ErrorCode("B016", "Cannot parse float constant");
    public static final ErrorCode NoLoop = new ErrorCode("B017", "No enclosing loop out of which to break or continue");
    public static final ErrorCode CannotApplyIncDec = new ErrorCode("B018", "Cannot apply '%s' to operand of type '%s'");
    public static final ErrorCode NewSupportArraysOnly = new ErrorCode("B019", "new expression support only arrays");
    public static final ErrorCode InvalidArrayCreation = new ErrorCode("B020", "Array creation must have array size or array initializer");
    public static final ErrorCode ExpressionCannotBeSet = new ErrorCode("B021", "The left-hand side of an assignment must be a variable, writable property or indexer");
    public static final ErrorCode CannotIterate = new ErrorCode("B022", "foreach statement cannot operate on expression of type '%s'");
    public static final ErrorCode ForEachTypesNotMatch = new ErrorCode("B023", "foreach variable type and expression type doesn't match");
    public static final ErrorCode LambdaIsInvalidInCurrentContext = new ErrorCode("B024", "Lambda expression is invalid in this context");
    public static final ErrorCode NotFunction = new ErrorCode("B025", "Not a function");
    public static final ErrorCode CannotCastArgument = new ErrorCode("B026", "Argument '%d' cannot convert from '%s' to '%s'");
    public static final ErrorCode EmptyReturnStatement = new ErrorCode("B027", "Cannot return void");
    public static final ErrorCode AugmentedAssignmentInvalidType = new ErrorCode("B030", "Operator '%s' on types '%s' and '%s' returns '%s', which cannot be stored in '%2$s' by compound assignment");
    public static final ErrorCode NotAllPathReturnValue = new ErrorCode("B031", "Not all code paths return a value");
    public static final ErrorCode CannotAwaitNonFuture = new ErrorCode("B032", "Only expressions with type Future<?> can be awaited");
    public static final ErrorCode InvalidCallee = new ErrorCode("B033", "Cannot call %s");
    public static final ErrorCode AwaitInNonAsyncContext = new ErrorCode("B034", "Cannot use 'await' in non-async context");
    public static final ErrorCode TypeNotDefined = new ErrorCode("B035", "Type '%s' is not defined");
    public static final ErrorCode LetEmptyCollection = new ErrorCode("B036", "Cannot infer type of empty array. Please use 'new' syntax or replace 'let' with explicit array type.");
    public static final ErrorCode CannotInferCollectionExpressionTypes = new ErrorCode("B037", "Cannot infer collection expression types: Type at position 0: '%s', type at position %d: '%s'.");
    public static final ErrorCode RefTypeNotSupported = new ErrorCode("B038", "ref type for '%s' is not supported");
    public static final ErrorCode JavaTypeDoesNotExist = new ErrorCode("B039", "Java type '%s' does not exist");
    public static final ErrorCode JavaTypeNotAllowed = new ErrorCode("B040", "%s");
    public static final ErrorCode IdentifierIsNotType = new ErrorCode("B041", "'%s' is not a type");
    public static final ErrorCode MemberAlreadyDeclared = new ErrorCode("B042", "Member named '%s' already exists");
    public static final ErrorCode ConstructorAlreadyDeclared = new ErrorCode("B043", "Constructor with the same parameters already declared");
    public static final ErrorCode MethodAlreadyDeclared = new ErrorCode("B044", "Method with the same signature already declared");
    public static final ErrorCode ThisInvalidContext = new ErrorCode("B045", "'this' is invalid in this context");
    public static final ErrorCode LetInvalidContext = new ErrorCode("B046", "'let' is invalid in this context");
    public static final ErrorCode CastOperationNotAllowed = new ErrorCode("B047", "Implicit casting is not allowed for node of type %s");
    public static final ErrorCode InvalidRefExpression = new ErrorCode("B048", "Invalid ref expression");
    public static final ErrorCode LetUnboundLambda = new ErrorCode("B049", "Cannot assign lambda to 'let' variable");
    public static final ErrorCode CallableArgumentCountMismatch = new ErrorCode("B050", "Callable expects %d arguments");
    public static final ErrorCode CannotUseInOperator = new ErrorCode("B051", "Cannot use 'in' operator, since type '%s' does not have defined method 'contains' with parameter of type '%s' and return type 'boolean'");
    public static final ErrorCode ExtensionMethodAlreadyDeclared = new ErrorCode("B052", "Extension method with the same signature already declared");
    public static final ErrorCode BaseClassNoParameterlessConstructor = new ErrorCode("B053", "Base class does not have parameterless constructor");
    public static final ErrorCode BaseClassAlreadyHasMember = new ErrorCode("B054", "Base class has member with the same name.");
    public static final ErrorCode MethodOverrideReturnMismatch = new ErrorCode("B055", "Base class has method with the same name and parameters, but different return type");
    public static final ErrorCode OverrideMissing = new ErrorCode("B056", "Method with the same signature is defined in the base class. Did you miss 'override'?");
    public static final ErrorCode NonVirtualOverride = new ErrorCode("B057", "Only 'abstract' or 'virtual' methods can have 'override'. Did you miss 'virtual' in the base class?");
    public static final ErrorCode BaseInvalidContext = new ErrorCode("B058", "'base' is invalid in this context");
    public static final ErrorCode CannotInstantiateAbstractClass = new ErrorCode("B059", "Cannot instantiate abstract class");
    public static final ErrorCode BaseInvalidUse = new ErrorCode("B060", "'base' is only allowed for method calls");
    public static final ErrorCode CannotOverrideFinal = new ErrorCode("B061", "Cannot override final method");
    public static final ErrorCode NoConstructors = new ErrorCode("B062", "No constructors exist for '%s'");
    public static final ErrorCode ClassCircularInheritance = new ErrorCode("B063", "Class circular inheritance");
    public static final ErrorCode NoDefaultValue = new ErrorCode("B064", "Type '%s' does not have default value, please assign value for this variable");
    public static final ErrorCode TypeAliasLoop = new ErrorCode("B065", "Loop in type aliases");
    public static final ErrorCode LetNull = new ErrorCode("B066", "Cannot infer variable type from 'null'");
    public static final ErrorCode CannotAccessNullMembers = new ErrorCode("B067", "'.' operator is not allowed on 'null'");
    public static final ErrorCode ConstantExpressionExpected = new ErrorCode("B068", "Expression is not constant");
    public static final ErrorCode VariableRedeclarationInCondition = new ErrorCode("B069", "Variable '%s' is declared already");
    public static final ErrorCode BinaryOperationOverloadTwoParameters = new ErrorCode("B070", "Binary operator overload should have 2 parameters");
    public static final ErrorCode BinaryOperationOverloadShouldHaveOneParameterType = new ErrorCode("B071", "For binary operator overload one parameter should match current type");
    public static final ErrorCode BinaryOperationAlreadyDeclared = new ErrorCode("B072", "Binary operation with the same signature already declared");
    public static final ErrorCode BinaryOperatorCannotBeOverloaded = new ErrorCode("B073", "Binary operator '%s' cannot be overloaded");
    public static final ErrorCode BinaryOperatorCanReturnBooleanOnly = new ErrorCode("B074", "Binary operator '%s' should return boolean");
    public static final ErrorCode UnaryOperationOverloadOneParameters = new ErrorCode("B075", "Unary operator overload should have 1 parameter");
    public static final ErrorCode UnaryOperationOverloadShouldHaveSameParameter = new ErrorCode("B076", "For unary operator overload the parameter should match current type");
    public static final ErrorCode UnaryOperationAlreadyDeclared = new ErrorCode("B077", "Unary operation with the same signature already declared");
    public static final ErrorCode NoOverloadedFunctions = new ErrorCode("B078", "Function '%s' with %s arguments does not exist\n%s");
    public static final ErrorCode FunctionAlreadyDeclared = new ErrorCode("B079", "Function with the same signature already declared");
    public static final ErrorCode PrivateAccessDenied = new ErrorCode("B080", "Access to private member denied by Java security system: %s");
    public static final ErrorCode TypeReferenceNotAllowed = new ErrorCode("B081", "%s is a type, which is not valid in the given context");
    public static final ErrorCode ThrowInvalidType = new ErrorCode("B082", "'throw' requires '%s' type, but '%s' was provided");
    public static final ErrorCode RethrowNotAllowed = new ErrorCode("B083", "Rethrow statement is only allowed inside catch-blocks");
    public static final ErrorCode ThrowExpressionNotAllowed = new ErrorCode("B084", "'throw' expression is not allowed in this context");
    public static final ErrorCode MethodUsageNotAllowed = new ErrorCode("B085", "%s");
    public static final ErrorCode MultipleBaseClasses = new ErrorCode("B086", "Class cannot extend multiple classes");
    public static final ErrorCode AbstractMethodNotSupported = new ErrorCode("B088", "Abstract methods are not supported");
    public static final ErrorCode MissingInheritedMethodImplementation = new ErrorCode("B089", "Class does not implement inherited method '%s'");
    public static final ErrorCode FunctionInvalidArguments = new ErrorCode("B090", "Invalid arguments for function '%s'\nProvided argument types: (%s)\n%s");
    public static final ErrorCode ConstructorInvalidArguments = new ErrorCode("B091", "Invalid arguments for '%s' constructor\nProvided argument types: (%s)\n%s");
    public static final ErrorCode MethodInvalidArguments = new ErrorCode("B092", "Invalid arguments for method '%s'\nProvided argument types: (%s)\n%s");
    public static final ErrorCode CallableInvalidArguments = new ErrorCode("B093", "Invalid arguments for callable\nProvided argument types: (%s)\nExpected signature: %s");
    public static final ErrorCode VisibilityModifierNotAllowed = new ErrorCode("B094", "Visibility modifiers are only allowed on class fields, constructors, and methods");
    public static final ErrorCode PrivateMethodCannotBeVirtual = new ErrorCode("B095", "Private methods cannot be abstract or virtual");
    public static final ErrorCode CannotReduceMethodVisibility = new ErrorCode("B096", "Cannot reduce visibility when overriding a method");
    public static final ErrorCode LetOverloadedReference = new ErrorCode("B097", "'%s' has multiple overloads. Use an explicit function type instead of 'let'.");

    public static final ErrorCode StaticAccessRequiresType = new ErrorCode("B098", "Static member access requires a type");
    public static final ErrorCode ArrayInitializerRequiresArrayType = new ErrorCode("B099", "An array initializer requires an array type");

    public static final ErrorCode AmbiguousImport = new ErrorCode("B100", "Ambiguous type '%s' matches both '%s' and '%s'");

    public static final ErrorCode NotGenericType = new ErrorCode("B102", "Type '%s' does not accept type arguments");
    public static final ErrorCode GenericArityMismatch = new ErrorCode("B103", "Type '%s' expects %d type argument(s), got %d");
    public static final ErrorCode InvalidTypeArgumentBound = new ErrorCode("B104", "Type argument '%s' must satisfy the bound '%s' of '%s'");
    public static final ErrorCode GenericOwnerRequired = new ErrorCode("B105", "Type '%s' requires a parameterized enclosing class");
    public static final ErrorCode ErasedTypeCheck = new ErrorCode("B106", "Cannot check type arguments of '%s' at runtime");
    public static final ErrorCode GenericArrayCreation = new ErrorCode("B107", "Cannot create an array of parameterized type '%s'");
    public static final ErrorCode DuplicateInterface = new ErrorCode("B108", "Interface '%s' already appears in the base list after erasure");
    public static final ErrorCode ConflictingInterfaceArguments = new ErrorCode("B109", "Cannot inherit both '%s' and '%s'");
    public static final ErrorCode InheritedMethodErasureClash = new ErrorCode("B110", "Method '%s' has the same erased parameters as an inherited method with a different signature");

    public static final ErrorCode TypeArgumentsNotAllowed = new ErrorCode("B111", "Only generic Java methods accept type arguments");
    public static final ErrorCode GenericMethodArityMismatch = new ErrorCode("B112", "No overload of '%s' accepts %d type argument(s)");

    public static final ErrorCode AmbiguousLambdaTarget = new ErrorCode("B113", "Cannot choose an overload of '%s' using the lambda return type. Specify the type arguments in the lambda.");

    public static final ErrorCode AmbiguousArgumentTarget = new ErrorCode("B114", "Multiple overloads match the nested call. Specify its type arguments.");

    public static final ErrorCode ArgumentInferenceLimit = new ErrorCode("B115", "Too many possible argument types. Specify the type arguments in the nested call.");

    public static final ErrorCode PatternVariableWithoutScope = new ErrorCode("B116", "Pattern variable '%s' is not available in any scope. Remove the variable name to use a type check.");

    public static final ErrorCode AmbiguousMethodReferenceTarget = new ErrorCode("B117", "Multiple overloads accept the method reference. Assign it to a typed variable first.");

    public static final ErrorCode CannotInferCollectionElementType = new ErrorCode("B118", "Cannot infer an array element type from '%s'. Specify an array type.");

    public static final ErrorCode VoidPatternInput = new ErrorCode("B119", "Cannot apply 'is' to a void expression");

    public static final ErrorCode VoidCastInput = new ErrorCode("B120", "Cannot cast a void expression");

    public static final ErrorCode RuntimeOperandNeedsType = new ErrorCode("B121", "This expression needs a target type. Assign it to an explicitly typed variable first.");

    public static final ErrorCode VoidTypeOfInput = new ErrorCode("B122", "Cannot apply '#typeof' to a void expression");

    public static final ErrorCode VoidInitializer = new ErrorCode("B123", "Cannot initialize a variable with a void expression");

    public static final ErrorCode InternalError = new ErrorCode("B999", "Internal error: %s");
}