package dev.rjc.compiler.nativebridge;

import java.util.List;
import java.util.Objects;

/** Attributed operations admitted by the native region frontend. */
final class NativeIr {
    private NativeIr() {}

    sealed interface Type permits Int, ValueRecord, Slice, OwnedArray {}
    enum Int implements Type { I32 }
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
                bytes = Math.addExact(bytes, field instanceof ValueRecord nested ? nested.bytes() : Integer.BYTES);
                if (bytes > MAX_INLINE_BYTES) throw new IllegalArgumentException("inline record exceeds 4096 bytes");
            }
            return bytes;
        }
    }
    record Slice(Type element) implements Type { Slice { requireValue(element); } }
    record OwnedArray(Type element) implements Type { OwnedArray { requireValue(element); } }
    record Local(String name, Type type) {
        Local { Objects.requireNonNull(type); }
    }

    sealed interface Expr permits Constant, Read, IntBinary, StaticCall, TakeField, Construct, Borrow {
        Type type();
    }

    record Constant(int value) implements Expr {
        @Override public Type type() { return Int.I32; }
    }
    record Read(Local local) implements Expr {
        @Override public Type type() { return local.type(); }
    }
    enum Operator { ADD, SUBTRACT, MULTIPLY, DIVIDE }
    record IntBinary(Operator operator, Expr left, Expr right) implements Expr {
        IntBinary {
            Objects.requireNonNull(operator);
            requireType(left, Int.I32);
            requireType(right, Int.I32);
            if (operator == Operator.DIVIDE && (!(right instanceof Constant literal) || literal.value() == 0)) {
                throw new IllegalArgumentException("division requires a proven nonzero literal");
            }
        }
        @Override public Type type() { return Int.I32; }
    }
    record StaticCall(String target, List<Type> parameters, List<Expr> arguments) implements Expr {
        StaticCall {
            parameters = List.copyOf(parameters);
            arguments = List.copyOf(arguments);
            requireArguments(parameters, arguments);
        }
        @Override public Type type() { return Int.I32; }
    }
    record TakeField(Expr receiver, int index) implements Expr {
        TakeField {
            if (!(receiver.type() instanceof ValueRecord record) || index < 0 || index >= record.fields().size()) {
                throw new IllegalArgumentException("invalid record projection");
            }
        }
        @Override public Type type() { return ((ValueRecord) receiver.type()).fields().get(index); }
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
        @Override public Type type() { return new Slice(((OwnedArray) array.type()).element()); }
    }
    record Let(Local local, Expr value) {
        Let { requireType(value, local.type()); }
    }
    record Reduction(Local input, Local item, Expr contribution) {
        Reduction {
            if (!input.type().equals(new Slice(item.type()))) throw new IllegalArgumentException("invalid reduction input");
            requireType(contribution, Int.I32);
        }
    }

    sealed interface Initialization permits Zeroed, FullFill {}
    enum Zeroed implements Initialization { INTS }
    record FullFill(Local index, Expr value) implements Initialization {
        FullFill {
            if (index.type() != Int.I32) throw new IllegalArgumentException("array fill requires an int index");
        }
    }
    record OwnedRegion(Local length, Local array, Initialization initialization, Expr result) {
        OwnedRegion {
            if (length.type() != Int.I32 || !(array.type() instanceof OwnedArray storage)) {
                throw new IllegalArgumentException("allocation requires an int length and owned storage");
            }
            switch (initialization) {
                case Zeroed ignored -> {
                    if (storage.element() != Int.I32) throw new IllegalArgumentException("zero initialization requires int elements");
                }
                case FullFill fill -> requireType(fill.value(), storage.element());
            }
            requireType(result, Int.I32);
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
        if (!(type instanceof Int || type instanceof ValueRecord)) {
            throw new IllegalArgumentException("native element type requires a scalar or value record");
        }
    }
}
