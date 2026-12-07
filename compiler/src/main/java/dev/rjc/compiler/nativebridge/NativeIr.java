package dev.rjc.compiler.nativebridge;

import java.util.List;
import java.util.Objects;

/** Attributed operations admitted by the native region frontend. */
final class NativeIr {
    private NativeIr() {}

    sealed interface Type permits Primitive, ValueRecord, Slice, OwnedArray {}
    record ValueRecord(String name, List<Type> fields, int bytes) implements Type {
        private static final int MAX_INLINE_BYTES = 4096;

        ValueRecord(String name, List<Type> fields) {
            this(name, fields, width(fields));
        }

        ValueRecord {
            fields = List.copyOf(fields);
            if (bytes != width(fields)) throw new IllegalArgumentException("incorrect record layout width");
        }

        private static int width(List<Type> fields) {
            if (fields.isEmpty()) throw new IllegalArgumentException("a native record needs one or more value fields");
            int bytes = 0;
            for (var field : fields) {
                requireValue(field);
                bytes = align(bytes, alignment(field)) + size(field);
                if (bytes > MAX_INLINE_BYTES) throw new IllegalArgumentException("inline record exceeds 4096 bytes");
            }
            int padded = align(bytes, fields.stream().mapToInt(NativeIr::alignment).max().orElseThrow());
            if (padded > MAX_INLINE_BYTES) throw new IllegalArgumentException("inline record exceeds 4096 bytes");
            return padded;
        }
    }
    static int size(Type type) {
        return switch (type) {
            case Primitive primitive -> primitive.bytes;
            case ValueRecord record -> record.bytes();
            default -> throw new IllegalArgumentException("storage requires an inline value");
        };
    }
    private static int alignment(Type type) {
        return type instanceof ValueRecord record
                ? record.fields().stream().mapToInt(NativeIr::alignment).max().orElseThrow()
                : size(type);
    }
    private static int align(int bytes, int alignment) {
        return (bytes + alignment - 1) & -alignment;
    }
    record Slice(Type element, boolean stableStorage) implements Type {
        Slice(Type element) { this(element, false); }
        Slice { requireValue(element); }
    }
    record OwnedArray(Type element) implements Type { OwnedArray { requireValue(element); } }
    record Local(String name, Type type) {
        Local { Objects.requireNonNull(type); }
    }

    sealed interface Expr permits Constant, Read, ArrayLength, Binary, Unary, Convert, Select, StaticCall, Construct, Borrow {
        Type type();
    }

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
            if (!valid) throw new IllegalArgumentException("literal does not match its primitive type");
        }
    }
    sealed interface Projection permits Field, Index {
        Type apply(Type input);
    }
    record Field(int index) implements Projection {
        @Override public Type apply(Type input) {
            if (!(input instanceof ValueRecord record) || index < 0 || index >= record.fields().size()) {
                throw new IllegalArgumentException("invalid record projection");
            }
            return record.fields().get(index);
        }
    }
    record Index(Expr index) implements Projection {
        Index {
            requireType(index, Primitive.I32);
        }
        @Override public Type apply(Type input) {
            return switch (input) {
                case OwnedArray array -> array.element();
                case Slice slice -> slice.element();
                default -> throw new IllegalArgumentException("index requires an array or slice");
            };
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
            return base.type() instanceof OwnedArray array && array.element() instanceof Primitive
                    && projections.size() == 1 && projections.getFirst() instanceof Index;
        }

        boolean indexedPrimitiveRead() {
            return (base.type() instanceof OwnedArray || base.type() instanceof Slice slice && slice.stableStorage())
                    && !projections.isEmpty() && projections.getFirst() instanceof Index
                    && type() instanceof Primitive;
        }

        private static Type projectedType(Local base, List<Projection> path) {
            Type current = base.type();
            for (var projection : path) current = projection.apply(current);
            return current;
        }
    }
    record Read(Place place) implements Expr {
        Read(Local local) { this(new Place(local)); }
        Read {
            if (place.projections().stream().anyMatch(Index.class::isInstance) && !place.indexedPrimitiveRead()) {
                throw new IllegalArgumentException("indexed reads require an owned array or a verified stable borrow");
            }
        }
        @Override public Type type() { return place.type(); }
    }
    record ArrayLength(Local array) implements Expr {
        ArrayLength {
            if (!(array.type() instanceof OwnedArray) && !(array.type() instanceof Slice slice && slice.stableStorage())) {
                throw new IllegalArgumentException("length requires an owned array or a verified stable borrow");
            }
        }
        @Override public Type type() { return Primitive.I32; }
    }
    record Binary(PrimitiveOperator operator, Expr left, Expr right) implements Expr {
        Binary { PrimitiveSemantics.binaryResult(operator, left, right); }
        @Override public Primitive type() { return PrimitiveSemantics.binaryResult(operator, left, right); }
        boolean checksZero() { return PrimitiveSemantics.needsZeroCheck(operator, left, right); }
    }
    record Unary(PrimitiveOperator operator, Expr operand) implements Expr {
        Unary { PrimitiveSemantics.unaryResult(operator, operand); }
        @Override public Primitive type() { return PrimitiveSemantics.unaryResult(operator, operand); }
    }
    record Convert(Primitive type, Expr operand) implements Expr {
        Convert {
            var source = PrimitiveSemantics.primitive(operand);
            if ((source == Primitive.BOOL) != (type == Primitive.BOOL)) {
                throw new IllegalArgumentException("boolean cannot be converted to or from a numeric type");
            }
        }
    }
    record Select(Expr condition, Expr onTrue, Expr onFalse) implements Expr {
        Select {
            requireType(condition, Primitive.BOOL);
            requireType(onFalse, PrimitiveSemantics.primitive(onTrue));
        }
        @Override public Type type() { return onTrue.type(); }
    }
    record Signature(Type result, List<Type> parameters) {
        Signature {
            Objects.requireNonNull(result);
            parameters = List.copyOf(parameters);
        }
    }
    record StaticCall(String target, Signature signature, List<Expr> arguments) implements Expr {
        StaticCall {
            arguments = List.copyOf(arguments);
            requireArguments(signature.parameters(), arguments);
        }
        @Override public Type type() { return signature.result(); }
    }
    record Construct(ValueRecord type, List<Expr> arguments) implements Expr {
        Construct {
            arguments = List.copyOf(arguments);
            requireArguments(type.fields(), arguments);
        }
    }
    record Borrow(Read array) implements Expr {
        Borrow {
            if (!(array.type() instanceof OwnedArray)) throw new IllegalArgumentException("borrow requires an owned array");
        }
        @Override public Type type() { return new Slice(((OwnedArray) array.type()).element(), true); }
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
                throw new IllegalArgumentException("parameter locals must match the signature");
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
                case StaticCall call -> call.arguments().stream().anyMatch(ScalarRegion::mayFail);
                case Construct record -> record.arguments().stream().anyMatch(ScalarRegion::mayFail);
                case Borrow ignored -> false;
                case Constant ignored -> false;
                case ArrayLength ignored -> false;
                case Read read -> read.place().indexedPrimitiveRead();
            };
        }
    }
    record Reduction(Local input, Local item, Expr contribution) {
        Reduction {
            if (!input.type().equals(new Slice(item.type()))) throw new IllegalArgumentException("invalid reduction input");
            requireType(contribution, Primitive.I32);
        }
    }

    sealed interface Initialization permits Zeroed, FullFill {}
    enum Zeroed implements Initialization { PRIMITIVES }
    record FullFill(Place target, Expr value) implements Initialization {
        FullFill {
            if (target.projections().size() != 1 || !(target.projections().getFirst() instanceof Index index)
                    || !(index.index() instanceof Read read) || !read.place().projections().isEmpty()
                    || !(target.base().type() instanceof OwnedArray)) {
                throw new IllegalArgumentException("complete fill requires a single index into the owned array");
            }
            requireType(value, target.type());
        }
        Local index() { return ((Read) ((Index) target.projections().getFirst()).index()).place().base(); }
    }
    record OwnedRegion(Local length, Local array, Initialization initialization, Expr result) {
        OwnedRegion {
            if (length.type() != Primitive.I32 || !(array.type() instanceof OwnedArray storage)) {
                throw new IllegalArgumentException("allocation requires an int length and owned storage");
            }
            switch (initialization) {
                case Zeroed ignored -> {
                    if (!(storage.element() instanceof Primitive)) {
                        throw new IllegalArgumentException("zero initialization requires primitive elements");
                    }
                }
                case FullFill fill -> {
                    if (!fill.target().base().equals(array)) throw new IllegalArgumentException("fill targets a different array");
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
        if (expected.size() != actual.size()) throw new IllegalArgumentException("native argument count mismatch");
        for (int i = 0; i < expected.size(); i++) requireType(actual.get(i), expected.get(i));
    }

    private static void requireType(Expr value, Type expected) {
        if (!expected.equals(value.type())) throw new IllegalArgumentException("native operand type mismatch");
    }

    private static void requireValue(Type type) {
        if (!(type instanceof Primitive || type instanceof ValueRecord)) {
            throw new IllegalArgumentException("native element type requires a scalar or value record");
        }
    }
}
