package dev.rjc.compiler.nativebridge;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Attributed operations admitted by the native region frontend. */
final class NativeIr {
    private NativeIr() {}

    sealed interface Type permits Primitive, ValueRecord, Slice, OwnedArray, RustValue, Bundle {}
    /**
     * A value of a generated Rust library type, such as {@code Option<i32>}, a tuple or
     * {@code core::cmp::Ordering}, or an owned one such as {@code Vec<i32>}. It lives in locals and
     * expressions of one native function. It has no Java layout: it cannot be a record field or
     * part of an exported signature. An array of them is a Rust value too, {@code [&mut T; N]},
     * which only a Rust library function makes. rustc checks its uses.
     *
     * <p>How a read of a local behaves depends on the access:
     * <ul>
     * <li>COPY: the value is Copy and a read copies it.
     * <li>OWNED: the value has one local for its whole life. The frontend creates a read of that
     * local only as the receiver or an argument of a Rust library function, and the read is a
     * {@code &mut} borrow for that call. It is never copied. Only a call whose
     * {@link StaticCall#moves()} names the argument takes it by value, as a Rust function with a {@code self}
     * receiver does; rustc then rejects a later use of the local.
     * <li>REBORROW: the value is a mutable reference such as {@code &mut [i32]}. A read reborrows
     * it, so the local stays usable; rustc rejects two reborrows that overlap. A helper's parameter that
     * the helper only reads is {@code &T} instead ({@link #sharedOf}), of which any number may live.
     * </ul>
     */
    record RustValue(String rust, String initial, Access access) implements Type {
        enum Access { COPY, OWNED, REBORROW }

        RustValue(String rust, String initial) { this(rust, initial, Access.COPY); }

        boolean owned() { return access == Access.OWNED; }

        /**
         * Whether a local of this type is declared without a first value: part of the Rust type
         * has no name and is left to rustc ({@code _}, the type of a closure inside
         * {@code core::iter::Map<I, _>}), or the type has no value to start with (a Drain, which
         * only a borrow of a collection makes; its initial value is {@link #ASSIGNED}). rustc
         * requires that the local is assigned before it is read, as javac does.
         */
        boolean inferred() { return rust.contains(", _>") || initial.equals(ASSIGNED) || rust.startsWith("RjcShared<"); }

        /** The initial value of a type that has none: a local of it starts unassigned. */
        static final String ASSIGNED = "<assigned before use>";

        /**
         * How the type of a reborrowed iterator starts ({@code Iterator.byRef}). The written
         * lifetime sets it apart from the {@code &mut} of a helper's parameter: this reference may
         * be given to a function that takes the iterator by value, as Rust's {@code by_ref} is for.
         */
        static final String BY_REF = "&'_ mut ";

        /** Whether this is the other type with an iterator in it reborrowed by {@code byRef}. */
        boolean reborrows(Type type) {
            return type instanceof RustValue value && rust.contains(BY_REF) && rust.replace(BY_REF, "").equals(value.rust().replace(BY_REF, ""));
        }

        /** Whether this is the shared reference to a value of the other type, or to the one that a mutable reference lends. */
        boolean sharedOf(Type type) {
            return access == Access.REBORROW && type instanceof RustValue value && (value.owned() && rust.equals("&" + value.rust())
                    || value.access() == Access.REBORROW && value.rust().startsWith("&mut ") && rust.equals("&" + value.rust().substring("&mut ".length())));
        }

        /**
         * The type of what a collection lends ({@code &V}, {@code (K, &V)}, {@code Option<&V>}), where Java's type names the
         * value itself. A reference is read as a helper's read-only parameter is; a tuple is taken apart by its components.
         */
        static RustValue lent(String rust) {
            return rust.startsWith("&") ? new RustValue(rust, ASSIGNED, Access.REBORROW)
                    : rust.startsWith("(") ? new RustValue(rust, ASSIGNED, Access.OWNED) : new RustValue(rust, "None");
        }

        /** The text of a type as a reference to a value of it is read: a collection lent, the parts of a tuple and an Option each, a Copy type itself. */
        static String read(String rust) {
            if (rust.startsWith("Option<")) return "Option<" + read(rust.substring("Option<".length(), rust.length() - 1)) + ">";
            if (rust.startsWith("(")) {
                return parts(rust).stream().map(RustValue::read).collect(java.util.stream.Collectors.joining(", ", "(", ")"));
            }
            return LENT.matcher(rust).lookingAt() ? "&" + rust : rust;
        }

        private static final java.util.regex.Pattern LENT = java.util.regex.Pattern.compile(
                "Vec<|String$|std::collections::(?:VecDeque|LinkedList|BTreeSet|BTreeMap)<|RjcHash(?:Set|Map)<|std::path::PathBuf$|std::ffi::OsString$");

        /** The components of a tuple type, or the arguments of a generic one. */
        static List<String> parts(String rust) {
            var parts = new java.util.ArrayList<String>();
            int depth = 0, start = 0;
            for (int at = 0; at < rust.length(); at++) {
                char letter = rust.charAt(at);
                if ("(<[".indexOf(letter) >= 0 && depth++ == 0) start = at + 1;
                boolean closes = ")]".indexOf(letter) >= 0 || letter == '>' && rust.charAt(at - 1) != '-';
                if (closes && --depth == 0 || letter == ',' && depth == 1) {
                    if (at > start) parts.add(rust.substring(start, at).strip());
                    start = at + 1;
                }
            }
            return parts;
        }

        /** The iterators over borrowed collections whose items hold a value of the collection, and the adapters that keep the items. */
        private static final java.util.regex.Pattern LENDING = java.util.regex.Pattern.compile("std::collections::(?:btree_map|hash_map)::(Iter|Range|Values)<"),
                KEEPING = java.util.regex.Pattern.compile("core::iter::(?:Filter|Take|Skip|StepBy|Rev|Peekable|Fuse|Inspect|TakeWhile|SkipWhile|Chain|Cycle)<"),
                PAIRING = java.util.regex.Pattern.compile("core::iter::(Enumerate|Zip)<");

        /** The item of an iterator of this type as Java names it and as Rust lends it; null when the iterator is none that lends. */
        static List<String> lentItem(String iterator) {
            if (iterator.startsWith(BY_REF)) return lentItem(iterator.substring(BY_REF.length()));
            if (iterator.startsWith("&mut ")) return lentItem(iterator.substring("&mut ".length()));
            var source = LENDING.matcher(iterator);
            if (source.lookingAt()) {
                var types = parts(iterator);
                String value = types.getLast(), key = types.get(types.size() - 2);
                if (read(value).equals(value)) return null;
                return source.group(1).equals("Values") ? List.of(value, read(value)) : List.of("(" + key + ", " + value + ")", "(" + key + ", " + read(value) + ")");
            }
            if (KEEPING.matcher(iterator).lookingAt()) return lentItem(parts(iterator).getFirst());
            var pairs = PAIRING.matcher(iterator);
            if (!pairs.lookingAt()) return null;
            var inner = parts(iterator);
            var last = lentItem(inner.getLast());
            if (pairs.group(1).equals("Enumerate")) return last == null ? null : List.of("(i64, " + last.get(0) + ")", "(i64, " + last.get(1) + ")");
            var first = lentItem(inner.getFirst());
            return first == null || last == null ? null : List.of("(" + first.get(0) + ", " + last.get(0) + ")", "(" + first.get(1) + ", " + last.get(1) + ")");
        }

        /** Whether this is what a collection lends of a value of the other type: a local takes its type from the value. */
        boolean lentFrom(Type type) {
            return type instanceof RustValue value && !rust.contains("&mut ") && !rust.contains(BY_REF)
                    && (rust.startsWith("&") || rust.startsWith("(") || rust.startsWith("Option<"))
                    && rust.length() > value.rust().length() && rust.replace("&", "").equals(value.rust().replace("&", ""));
        }

        /** Whether this is an array of Rust values, as {@code [&mut i32; _]}: rustc infers the length. */
        boolean array() { return rust.endsWith("; _]"); }

        /** The type of a closure argument: what it takes and what it yields. */
        static RustValue function(List<Type> parameters, Type result) {
            var text = new StringBuilder("impl FnMut(");
            for (int index = 0; index < parameters.size(); index++) {
                text.append(index == 0 ? "" : ", ").append(RustRegionSource.type(parameters.get(index)));
            }
            return new RustValue(text.append(") -> ").append(RustRegionSource.type(result)).toString(), "<closure>");
        }

        RustValue {
            if (rust.isBlank() || initial.isBlank()) throw new InvalidIr("a Rust value needs a type and an initial value");
        }
    }
    record ValueRecord(String name, List<Type> fields, int bytes) implements Type {
        /** The String of a record (rust/record_text.rs): the copies of a record have one text, which is counted. */
        static final RustValue TEXT = new RustValue("RjcText", "RjcText::default()", RustValue.Access.OWNED);

        /** Whether a record in it or itself has a String, so that a copy is a clone() and it has no form for Java. */
        boolean texts() {
            return fields.stream().anyMatch(field -> field.equals(TEXT) || JavaShared.is(field) || field instanceof ValueRecord nested && nested.texts());
        }

        private static final int MAX_INLINE_BYTES = 4096;

        ValueRecord(String name, List<Type> fields) {
            this(name, fields, width(fields));
        }

        ValueRecord {
            fields = List.copyOf(fields);
            if (bytes != width(fields)) throw new InvalidIr("incorrect record layout width");
        }

        private static int width(List<Type> fields) {
            if (fields.isEmpty()) throw new InvalidIr("a native record needs one or more value fields");
            int bytes = 0;
            for (var field : fields) {
                if (!field.equals(TEXT) && !JavaShared.is(field)) requireValue(field);
                bytes = align(bytes, alignment(field)) + size(field);
                if (bytes > MAX_INLINE_BYTES) throw new InvalidIr("inline record exceeds 4096 bytes");
            }
            int padded = align(bytes, fields.stream().mapToInt(NativeIr::alignment).max().orElseThrow());
            if (padded > MAX_INLINE_BYTES) throw new InvalidIr("inline record exceeds 4096 bytes");
            return padded;
        }
    }
    static int size(Type type) {
        return switch (type) {
            case Primitive primitive -> primitive.bytes;
            case ValueRecord record -> record.bytes();
            case RustValue text when text.equals(ValueRecord.TEXT) -> 16;
            case RustValue whole when JavaShared.is(whole) -> 8;
            default -> throw new InvalidIr("storage requires an inline value");
        };
    }
    private static int alignment(Type type) {
        return type instanceof ValueRecord record
                ? record.fields().stream().mapToInt(NativeIr::alignment).max().orElseThrow()
                : type.equals(ValueRecord.TEXT) ? 8 : size(type);
    }
    private static int align(int bytes, int alignment) {
        return (bytes + alignment - 1) & -alignment;
    }
    /** The byte offset of a field, by the rule of repr(C) that {@link ValueRecord#bytes()} follows. */
    static int offset(ValueRecord record, int field) {
        int bytes = 0;
        for (int index = 0; ; index++) {
            bytes = align(bytes, alignment(record.fields().get(index)));
            if (index == field) return bytes;
            bytes += size(record.fields().get(index));
        }
    }
    /** {@code &[T]}, or {@code &mut [T]} when mutable: the elements of an int[], a SharedView or a SharedArray. */
    record Slice(Type element, boolean stableStorage, boolean mutable) implements Type {
        Slice(Type element) { this(element, false); }
        Slice(Type element, boolean stableStorage) { this(element, stableStorage, false); }
        Slice {
            requireValue(element);
            if (mutable && !stableStorage) throw new InvalidIr("a writable slice requires stable storage");
        }
    }
    /**
     * A parameter that is a Java record holding shared arrays. It exists only while a method is
     * lowered: each component is a Rust parameter of its own, so several arrays of one record can
     * be borrowed at the same time.
     */
    record Bundle(String name, List<Type> fields) implements Type {
        Bundle { fields = List.copyOf(fields); }

        /** The parameter that carries the component at the index. */
        static Local part(Local bundle, int index) {
            return new Local(bundle.name() + "_" + index, ((Bundle) bundle.type()).fields().get(index));
        }

        /** The parameters of a function whose Java parameters are these. */
        static List<Local> flat(java.util.Collection<Local> parameters) {
            var flat = new java.util.ArrayList<Local>();
            for (var parameter : parameters) {
                if (parameter.type() instanceof Bundle bundle) {
                    flat.addAll(flat(java.util.stream.IntStream.range(0, bundle.fields().size()).mapToObj(index -> part(parameter, index)).toList()));
                } else {
                    flat.add(parameter);
                }
            }
            return List.copyOf(flat);
        }
    }
    /**
     * An array that native code owns: {@code Vec<T>}, or {@code [T; N]} when fixed. A fixed array is a
     * small Java array of primitives whose length is known where it is made ({@code new int[4]},
     * {@code {1, 2}}, the result of {@code toBeBytes}); the Java type does not name N, so rustc infers it
     * ({@code [T; _]}). Any other is a Vec: a length known when the code runs, an array of records, an
     * array a helper returns. A Java array variable is a reference, so an array has one local: the
     * frontend reads its elements, its length or a borrow, and reads it whole only to give it away in a
     * return, an assignment to a field or another variable, or as a row of an array of arrays: there the
     * local ends, which rustc checks. An array of arrays is a Vec of Vecs.
     */
    record OwnedArray(Type element, boolean fixed) implements Type {
        /** The limit of an inline record: these bytes are on the stack of the calling Java thread. */
        static final int MAX_FIXED_BYTES = 4096;

        OwnedArray(Type element) { this(element, false); }
        OwnedArray {
            requireValue(element);
            if (fixed && !(element instanceof Primitive)) throw new InvalidIr("a fixed array requires primitive elements");
        }
    }
    record Local(String name, Type type) {
        Local { Objects.requireNonNull(type); }
    }

    sealed interface Expr permits Constant, Text, Read, ArrayLength, Binary, Unary, Convert, Select, StaticCall, Construct, ArrayValue, Borrow, Closure, Effect {
        Type type();
    }

    @IrOperation(kind = "expression",
            invariant = "Literal carrier matches its primitive type",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeJarPackagingTest#lowersAnOwnedArrayAndBorrowsItAcrossClassesWithoutAHeapArrayParameter"})
    record Constant(Primitive type, Object value) implements Expr {
        Constant(int value) { this(Primitive.I32, value); }

        Constant {
            boolean valid = switch (type) {
                case I8 -> value instanceof Byte;
                case I16 -> value instanceof Short;
                case U16 -> value instanceof Character;
                case I32 -> value instanceof Integer;
                case I64 -> value instanceof Long;
                case F32 -> value instanceof Float;
                case F64 -> value instanceof Double;
                case BOOL -> value instanceof Boolean;
            };
            if (!valid) throw new InvalidIr("literal does not match its primitive type");
        }
    }
    @IrOperation(kind = "expression",
            invariant = "A Java string constant is a Rust str literal of the same Unicode scalar values; "
                    + "a constant with an unpaired surrogate, which no Rust str holds, is refused",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeExecutionTest#packagedNativeRunMatchesPlainJava"})
    record Text(String value) implements Expr {
        /** A Java String in native code: an immutable string, borrowed for the call that received it. */
        static final RustValue TYPE = new RustValue("&str", "\"\"");

        Text {
            Objects.requireNonNull(value, "value");
            for (int index = 0; index < value.length(); index++) {
                char character = value.charAt(index);
                if (Character.isHighSurrogate(character) && index + 1 < value.length()
                        && Character.isLowSurrogate(value.charAt(index + 1))) {
                    index++;
                } else if (Character.isSurrogate(character)) {
                    throw new InvalidIr("a string with an unpaired surrogate is not a Rust str");
                }
            }
        }

        @Override public Type type() { return TYPE; }
    }
    sealed interface Projection permits Field, Component, Index {
        Type apply(Type input);
    }
    @IrOperation(kind = "projection",
            invariant = "Projection follows a validated value-record field",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeSemanticCoverageTest#nestedRecordsRequireFreshNonNullConstructionAtEveryLevel",
            "NativeSemanticCoverageTest#composesPrimitiveRecordLayoutWithArrayPlacement"})
    record Field(int index) implements Projection {
        @Override public Type apply(Type input) {
            if (!(input instanceof ValueRecord record) || index < 0 || index >= record.fields().size()) {
                throw new InvalidIr("invalid record projection");
            }
            return record.fields().get(index);
        }
    }
    @IrOperation(kind = "projection",
            invariant = "An int index identifies an array element and uses a bounds check or a proven full-fill range",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeJarPackagingTest#lowersAnOwnedArrayAndBorrowsItAcrossClassesWithoutAHeapArrayParameter",
            "NativeSemanticCoverageTest#checksOwnedArrayReadsAndPreservesStoreEvaluationOrder"})
    record Index(Expr index) implements Projection {
        Index {
            requireType(index, Primitive.I32);
        }
        @Override public Type apply(Type input) {
            return switch (input) {
                case OwnedArray array -> array.element();
                case Slice slice -> slice.element();
                default -> throw new InvalidIr("index requires an array or slice");
            };
        }
    }
    @IrOperation(kind = "projection",
            invariant = "A component of a Rust tuple that is not Copy, named in place (t.1): a mutable reference in it is "
                    + "reborrowed, so the other components stay usable; rustc checks moves and overlapping borrows",
            checks = {
            "NativeJarPackagingTest#aTupleOfMutableReferencesIsReadByComponent",
            "NativeExecutionTest#packagedNativeRunMatchesPlainJava"})
    record Component(int index, Type type) implements Projection {
        Component {
            Objects.requireNonNull(type);
        }
        @Override public Type apply(Type input) {
            if (!(input instanceof RustValue value) || !value.owned() || !value.rust().startsWith("(") || index < 0) {
                throw new InvalidIr("a tuple component requires an owned Rust tuple");
            }
            return type;
        }
    }
    record Place(Local base, List<Projection> projections) {
        Place {
            projections = List.copyOf(projections);
            projectedType(base, projections);
        }
        Place(Local base) { this(base, List.of()); }

        Place project(Projection projection) {
            var path = new java.util.ArrayList<>(projections);
            path.add(projection);
            return new Place(base, path);
        }

        Type type() { return projectedType(base, projections); }

        boolean ownedPrimitiveElement() {
            return writableElement() && type() instanceof Primitive;
        }

        /** An element that can be replaced: a primitive, a record or a row of an owned array or of a writable slice. */
        boolean writableElement() {
            return (base.type() instanceof OwnedArray || base.type() instanceof Slice slice && slice.mutable()) && element();
        }

        /** An element of an array, or of a row of it: a[i], a[i][j]. */
        boolean element() {
            return !projections.isEmpty() && projections.stream().allMatch(Index.class::isInstance);
        }

        /** A row of an array of arrays: it is lent, not read. */
        boolean row() {
            return element() && type() instanceof OwnedArray;
        }

        /** The indexes that come before any field of the element. */
        int indexes() {
            int count = 0;
            while (count < projections.size() && projections.get(count) instanceof Index) count++;
            return count;
        }

        /** A read of an element or a part of it, which is copied: a primitive, or a record of a slice. */
        boolean indexedRead() {
            return (base.type() instanceof OwnedArray || base.type() instanceof Slice slice && slice.stableStorage())
                    && !projections.isEmpty() && projections.getFirst() instanceof Index
                    && (type() instanceof Primitive || type() instanceof ValueRecord || type().equals(ValueRecord.TEXT) || JavaShared.is(type()));
        }

        private static Type projectedType(Local base, List<Projection> path) {
            Type current = base.type();
            for (var projection : path) current = projection.apply(current);
            return current;
        }
    }
    @IrOperation(kind = "expression",
            invariant = "Reads a typed local or record field, with checked indexing on owned or stable borrowed storage",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeSemanticCoverageTest#arrayLoopSyntaxConvergesOnOneCheckedReduction",
            "NativeSemanticCoverageTest#composesPrimitiveRecordLayoutWithArrayPlacement",
            "NativeSemanticCoverageTest#checksOwnedArrayReadsAndPreservesStoreEvaluationOrder",
            "NativeSemanticCoverageTest#checksBorrowedRecordIndexBeforeProjectingNestedPrimitiveFields"})
    record Read(Place place) implements Expr {
        Read(Local local) { this(new Place(local)); }
        Read {
            if (place.projections().stream().anyMatch(Index.class::isInstance) && !place.indexedRead() && !place.row()) {
                throw new InvalidIr("indexed reads require an owned array or a verified stable borrow");
            }
        }
        @Override public Type type() { return place.type(); }
    }
    @IrOperation(kind = "expression",
            invariant = "Returns the length of the owned or stable borrowed array in Java int units",
            checks = {
            "NativeSemanticCoverageTest#checksOwnedArrayReadsAndPreservesStoreEvaluationOrder",
            "NativeSemanticCoverageTest#forwardsStableBorrowsWithPrimitiveArguments"})
    record ArrayLength(Place array) implements Expr {
        ArrayLength(Local array) { this(new Place(array)); }
        ArrayLength {
            if (!(array.type() instanceof OwnedArray) && !(array.type() instanceof Slice slice && slice.stableStorage())) {
                throw new InvalidIr("length requires an owned array or a verified stable borrow");
            }
        }
        @Override public Type type() { return Primitive.I32; }
    }
    @IrOperation(kind = "expression",
            invariant = "Promoted operands and operation types checked; dynamic integral faults propagate as Rust Result",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeSemanticCoverageTest#promotesPrimitivesAndPropagatesArithmeticFailureThroughTypedCalls"})
    record Binary(PrimitiveOperator operator, Expr left, Expr right) implements Expr {
        Binary { PrimitiveSemantics.binaryResult(operator, left, right); }
        @Override public Primitive type() { return PrimitiveSemantics.binaryResult(operator, left, right); }
        boolean checksZero() { return PrimitiveSemantics.needsZeroCheck(operator, left, right); }
    }
    @IrOperation(kind = "expression",
            invariant = "Unary numeric promotion and operation domain checked",
            checks = {
            "NativeSemanticCoverageTest#promotesPrimitivesAndPropagatesArithmeticFailureThroughTypedCalls"})
    record Unary(PrimitiveOperator operator, Expr operand) implements Expr {
        Unary { PrimitiveSemantics.unaryResult(operator, operand); }
        @Override public Primitive type() { return PrimitiveSemantics.unaryResult(operator, operand); }
    }
    @IrOperation(kind = "expression",
            invariant = "Boolean and numeric domains are separate; float narrowing to a small integral carrier first converts to int",
            checks = {
            "NativeSemanticCoverageTest#promotesPrimitivesAndPropagatesArithmeticFailureThroughTypedCalls"})
    record Convert(Primitive type, Expr operand) implements Expr {
        Convert {
            var source = PrimitiveSemantics.primitive(operand);
            if ((source == Primitive.BOOL) != (type == Primitive.BOOL)) {
                throw new InvalidIr("boolean cannot be converted to or from a numeric type");
            }
        }
    }
    @IrOperation(kind = "expression",
            invariant = "Condition is boolean, branches have the same promoted result type, and evaluation is lazy",
            checks = {
            "NativeSemanticCoverageTest#promotesPrimitivesAndPropagatesArithmeticFailureThroughTypedCalls"})
    record Select(Expr condition, Expr onTrue, Expr onFalse) implements Expr {
        Select {
            requireType(condition, Primitive.BOOL);
            // A record of the native scope is a Copy struct: both arms have its layout.
            requireType(onFalse, onTrue.type() instanceof RustValue || onTrue.type() instanceof ValueRecord
                    ? onTrue.type() : PrimitiveSemantics.primitive(onTrue));
        }
        @Override public Type type() { return onTrue.type(); }
    }
    record Signature(Type result, List<Type> parameters) {
        Signature {
            Objects.requireNonNull(result);
            parameters = List.copyOf(parameters);
        }
    }
    @IrOperation(kind = "expression",
            invariant = "Selected target and ordered arguments checked against parameter types",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeJarPackagingTest#lowersAnOwnedArrayAndBorrowsItAcrossClassesWithoutAHeapArrayParameter"})
    record StaticCall(String target, Signature signature, List<Expr> arguments, boolean fallible, Moves moves) implements Expr {
        /**
         * Which owned arguments the function takes by value: none, all (a Rust function with a
         * {@code self} receiver, as {@code skip}), or all but the first (a {@code &mut self}
         * receiver and an argument taken by value, as {@code Vec::extend}).
         */
        enum Moves {
            NONE, ALL, REST;

            boolean moves(int argument) { return this == ALL || this == REST && argument != 0; }
        }

        /** A call that cannot fail by itself. */
        StaticCall(String target, Signature signature, List<Expr> arguments) { this(target, signature, arguments, false, Moves.NONE); }

        /** A call that borrows its owned arguments. */
        StaticCall(String target, Signature signature, List<Expr> arguments, boolean fallible) {
            this(target, signature, arguments, fallible, Moves.NONE);
        }

        StaticCall {
            arguments = List.copyOf(arguments);
            requireArguments(signature.parameters(), arguments);
            // A fault inside a closure leaves through the call that took it: that call, or a later
            // call on its result, catches the unwinding. Only a fallible function does.
            if (!fallible && arguments.stream().anyMatch(Closure.class::isInstance)) {
                throw new InvalidIr("a call that takes a closure must be fallible");
            }
        }
        @Override public Type type() { return signature.result(); }
    }
    @IrOperation(kind = "expression",
            invariant = "Every field receives a value of the required type",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeSemanticCoverageTest#nestedRecordsRequireFreshNonNullConstructionAtEveryLevel"})
    record Construct(ValueRecord type, List<Expr> arguments) implements Expr {
        Construct {
            arguments = List.copyOf(arguments);
            requireArguments(type.fields(), arguments);
        }
    }
    @IrOperation(kind = "expression",
            invariant = "A fresh fixed array of primitives: one value per element, or all zero, within the inline limit",
            checks = {
            "NativeSemanticCoverageTest#fixedArraysCheckTheirLengthElementsAndBorrows",
            "NativeExecutionTest#packagedNativeRunMatchesPlainJava"})
    record ArrayValue(Primitive element, int length, List<Expr> values) implements Expr {
        ArrayValue {
            values = List.copyOf(values);
            if (length < 0 || (long) length * element.bytes > OwnedArray.MAX_FIXED_BYTES) {
                throw new InvalidIr("a fixed native array has at most " + OwnedArray.MAX_FIXED_BYTES + " bytes; use a vector for more");
            }
            if (!values.isEmpty() && values.size() != length) throw new InvalidIr("a fixed array needs a value for each element");
            for (var value : values) requireType(value, element);
        }
        @Override public Type type() { return new OwnedArray(element, true); }
    }
    @IrOperation(kind = "expression",
            invariant = "A Rust-owned array provides a scoped shared slice, or a mutable one for a row, a fixed array or a helper that writes it; rustc checks "
                    + "overlapping borrows, and the call graph checks the stable origin",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeJarPackagingTest#lowersAnOwnedArrayAndBorrowsItAcrossClassesWithoutAHeapArrayParameter",
            "NativeSemanticCoverageTest#forwardsStableBorrowsWithPrimitiveArguments"})
    record Borrow(Expr array, Type type) implements Expr {
        /** The Rust element types a Java array holds: Java's byte also carries u8, and so on. */
        private static final Map<Type, Set<String>> CARRIED = Map.of(Primitive.I8, Set.of("i8", "u8"), Primitive.I32, Set.of("i32", "u32"),
                Primitive.I64, Set.of("i64", "u64", "isize", "usize"));

        /** The slice a helper with an array parameter that it only reads receives. */
        Borrow(Read array) {
            this(array, new Slice(array.type() instanceof OwnedArray owned ? owned.element() : Primitive.I32, true));
        }

        Borrow {
            boolean fixed = array.type() instanceof OwnedArray owned && owned.fixed();
            // An array parameter is a shared slice already, which is passed on as another view of it.
            boolean lent = array instanceof Read && (array.type() instanceof OwnedArray
                    || array.type() instanceof Slice elements && elements.stableStorage() && type instanceof RustValue);
            // f(g()): the array that a call makes lives until the end of the statement.
            lent |= array instanceof StaticCall && array.type() instanceof OwnedArray && type instanceof Slice;
            if (!fixed && !lent) throw new InvalidIr("borrow requires an owned array");
            var element = element(array.type());
            var slice = RustRegionSource.SliceParameter.of(type);
            // A row that a local names, or an array for a helper that writes it, is lent for writing: rustc refuses another use meanwhile.
            boolean written = array.type() instanceof OwnedArray && type.equals(new Slice(element, true, true));
            boolean matches = type.equals(new Slice(element, true)) || written
                    || slice != null && !slice.text() && (fixed || !slice.mutable())
                            && CARRIED.getOrDefault(element, Set.of(RustRegionSource.type(element))).contains(slice.element());
            if (!matches) throw new InvalidIr("an array is borrowed as a slice of its elements");
        }

        boolean mutable() { return type instanceof RustValue slice && slice.rust().startsWith("&mut ") || type instanceof Slice own && own.mutable(); }

        Type element() { return element(array.type()); }

        private static Type element(Type array) {
            return array instanceof Slice slice ? slice.element() : ((OwnedArray) array).element();
        }

        /** The slice's element type when it is not the array's own, else null. */
        String viewed() {
            var slice = RustRegionSource.SliceParameter.of(type);
            return slice == null || slice.element().equals(RustRegionSource.type(element())) ? null : slice.element();
        }
    }
    @IrOperation(kind = "expression",
            invariant = "Stores to locals and array elements, and then a value that is copied: an assignment, a compound assignment or a step used as a value. "
                    + "A Rust block in the place of the expression, so that it runs where Java evaluates it",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "JavaCollectionsTest#theBasicsOfJavaGiveTheResultsOfJava"})
    record Effect(List<ScalarFlow.Statement> stores, Expr value) implements Expr {
        Effect {
            stores = List.copyOf(stores);
            if (stores.isEmpty() || !stores.stream().allMatch(store -> store instanceof ScalarFlow.Store || store instanceof ScalarFlow.WriteElement)) {
                throw new InvalidIr("an expression with an effect has stores only");
            }
            if (!(value.type() instanceof Primitive || value.type() instanceof ValueRecord || value.type() instanceof RustValue copied && copied.access() == RustValue.Access.COPY)) {
                throw new InvalidIr("the value of an assignment is copied");
            }
        }

        @Override public Type type() { return value.type(); }
    }
    @IrOperation(kind = "expression",
            invariant = "A Rust closure from a Java lambda or method reference: typed parameters and one expression "
                    + "or a block of checked statements; rustc checks what it borrows from the enclosing function. "
                    + "A fault in the body unwinds to the fallible call that took the closure, which returns it",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "NativeExecutionTest#packagedNativeRunMatchesPlainJava"})
    record Closure(List<Local> parameters, Expr body, ScalarFlow.Graph block) implements Expr {
        /** A closure whose body is one expression. */
        Closure(List<Local> parameters, Expr body) { this(parameters, body, null); }

        /** A closure whose body is a block of statements. Its graph may also read locals of the function around it. */
        Closure(List<Local> parameters, ScalarFlow.Graph block) { this(parameters, null, block); }

        Closure {
            parameters = List.copyOf(parameters);
            if ((body == null) == (block == null)) throw new InvalidIr("a closure has an expression or a block");
            if (block != null && !block.parameters().containsAll(parameters)) {
                throw new InvalidIr("a closure's block must know the closure's parameters");
            }
        }

        Type result() { return body != null ? body.type() : block.signature().result(); }

        @Override public Type type() {
            return RustValue.function(parameters.stream().map(Local::type).toList(), result());
        }
    }
    record Let(Local local, Expr value) {
        Let { requireType(value, local.type()); }
    }
    sealed interface ScalarBody permits ScalarRegion, ScalarFlow.Graph {
        Signature signature();
        List<Local> parameters();
        boolean mayFail();
    }

    record ScalarRegion(Signature signature, List<Local> parameters, List<Let> locals, Expr result) implements ScalarBody {
        ScalarRegion {
            parameters = List.copyOf(parameters);
            locals = List.copyOf(locals);
            if (!signature.parameters().equals(parameters.stream().map(Local::type).toList())) {
                throw new InvalidIr("parameter locals must match the signature");
            }
            requireType(result, signature.result());
        }

        @Override public boolean mayFail() {
            return locals.stream().anyMatch(local -> mayFail(local.value())) || mayFail(result);
        }

        static boolean mayFail(Expr expression) {
            return switch (expression) {
                case Binary binary -> binary.checksZero() || mayFail(binary.left()) || mayFail(binary.right());
                case Unary unary -> mayFail(unary.operand());
                case Convert convert -> mayFail(convert.operand());
                case Select select -> mayFail(select.condition()) || mayFail(select.onTrue()) || mayFail(select.onFalse());
                case StaticCall call -> call.fallible() || call.arguments().stream().anyMatch(ScalarRegion::mayFail);
                case Construct record -> record.arguments().stream().anyMatch(ScalarRegion::mayFail);
                case ArrayValue array -> array.values().stream().anyMatch(ScalarRegion::mayFail);
                case Borrow borrow -> mayFail(borrow.array());
                case Closure ignored -> false;
                case Effect effect -> ScalarFlow.mayFail(effect.stores()) || mayFail(effect.value());
                case Constant ignored -> false;
                case Text ignored -> false;
                case ArrayLength length -> !length.array().projections().isEmpty();
                case Read read -> read.place().indexedRead() || read.place().row();
            };
        }
    }
    record Reduction(Local input, Local item, Expr contribution) {
        Reduction {
            if (!input.type().equals(new Slice(item.type()))) throw new InvalidIr("invalid reduction input");
            requireType(contribution, Primitive.I32);
        }
    }

    sealed interface Initialization permits Zeroed, FullFill {}
    @IrOperation(kind = "initialization",
            invariant = "Default initialization is allowed for primitive elements",
            checks = {
            "NativeSemanticCoverageTest#irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry",
            "benchmarks/native-kernel/owned_array_bench.rs#checks_size_before_allocating_and_zeroes_unwritten_elements"})
    enum Zeroed implements Initialization { PRIMITIVES }
    @IrOperation(kind = "initialization",
            invariant = "The frontend proves all indices are written and the IR checks the target place and element type",
            checks = {
            "NativeJarPackagingTest#lowersAnOwnedArrayAndBorrowsItAcrossClassesWithoutAHeapArrayParameter",
            "NativeSemanticCoverageTest#composesPrimitiveRecordLayoutWithArrayPlacement"})
    record FullFill(Place target, Expr value) implements Initialization {
        FullFill {
            if (target.projections().size() != 1 || !(target.projections().getFirst() instanceof Index index)
                    || !(index.index() instanceof Read read) || !read.place().projections().isEmpty()
                    || !(target.base().type() instanceof OwnedArray)) {
                throw new InvalidIr("complete fill requires a single index into the owned array");
            }
            requireType(value, target.type());
        }
        Local index() { return ((Read) ((Index) target.projections().getFirst()).index()).place().base(); }
    }
    record OwnedRegion(Local length, Local array, Initialization initialization, Expr result) {
        OwnedRegion {
            if (length.type() != Primitive.I32 || !(array.type() instanceof OwnedArray storage)) {
                throw new InvalidIr("allocation requires an int length and owned storage");
            }
            switch (initialization) {
                case Zeroed ignored -> {
                    if (!(storage.element() instanceof Primitive)) {
                        throw new InvalidIr("zero initialization requires primitive elements");
                    }
                }
                case FullFill fill -> {
                    if (!fill.target().base().equals(array)) throw new InvalidIr("fill targets a different array");
                }
            }
            requireType(result, Primitive.I32);
        }

        boolean mayFail() {
            return ScalarRegion.mayFail(result)
                    || initialization instanceof FullFill fill && ScalarRegion.mayFail(fill.value());
        }
    }

    private static void requireArguments(List<Type> expected, List<Expr> actual) {
        if (expected.size() != actual.size()) throw new InvalidIr("native argument count mismatch");
        for (int i = 0; i < expected.size(); i++) {
            // An owned value is lent to a parameter that is the shared reference to it.
            if (!(expected.get(i) instanceof RustValue reference && reference.sharedOf(actual.get(i).type()))) requireType(actual.get(i), expected.get(i));
        }
    }

    private static void requireType(Expr value, Type expected) {
        if (!expected.equals(value.type())) throw new InvalidIr("native operand type mismatch");
    }

    private static void requireValue(Type type) {
        if (!(type instanceof Primitive || type instanceof ValueRecord || type instanceof OwnedArray row && !row.fixed())) {
            throw new InvalidIr("native element type requires a scalar, a value record or an array of these");
        }
    }
}
