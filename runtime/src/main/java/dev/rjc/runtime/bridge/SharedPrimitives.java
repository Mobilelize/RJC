package dev.rjc.runtime.bridge;

/**
 * Shared arrays of plain primitives. The element type is the box class because a Java type
 * argument must be one. The JIT removes the box when {@code set} unboxes before the index check;
 * after it, a write costs six times as much (docs/BENCHMARK-RESULTS.md).
 */
final class SharedPrimitives {
    private SharedPrimitives() {}

    /** The array for a primitive type or its box, or null for another type. */
    static SharedArray<?> of(Class<?> type, int length) {
        if (type == byte.class || type == Byte.class) return new Bytes(length);
        if (type == boolean.class || type == Boolean.class) return new Booleans(length);
        if (type == short.class || type == Short.class) return new Shorts(length);
        if (type == char.class || type == Character.class) return new Characters(length);
        if (type == int.class || type == Integer.class) return new Integers(length);
        if (type == long.class || type == Long.class) return new Longs(length);
        if (type == float.class || type == Float.class) return new Floats(length);
        if (type == double.class || type == Double.class) return new Doubles(length);
        return null;
    }

    private static final class Bytes extends SharedArray<Byte> {
        Bytes(int length) {
            super(Byte.class, length, 1);
        }

        private Bytes(SharedArray<Byte> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Byte> part(int start, int length) {
            return new Bytes(this, start, length);
        }

        @Override
        public Byte get(int index) {
            byte value = memory.get(offset(index));
            keep();
            return value;
        }

        @Override
        public void set(int index, Byte value) {
            byte bits = value;
            memory.put(offset(index), bits);
            keep();
        }
    }

    private static final class Booleans extends SharedArray<Boolean> {
        Booleans(int length) {
            super(Boolean.class, length, 1);
        }

        private Booleans(SharedArray<Boolean> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Boolean> part(int start, int length) {
            return new Booleans(this, start, length);
        }

        @Override
        public Boolean get(int index) {
            boolean value = memory.get(offset(index)) != 0;
            keep();
            return value;
        }

        @Override
        public void set(int index, Boolean value) {
            boolean bits = value;
            memory.put(offset(index), (byte) (bits ? 1 : 0));
            keep();
        }
    }

    private static final class Shorts extends SharedArray<Short> {
        Shorts(int length) {
            super(Short.class, length, 2);
        }

        private Shorts(SharedArray<Short> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Short> part(int start, int length) {
            return new Shorts(this, start, length);
        }

        @Override
        public Short get(int index) {
            short value = memory.getShort(offset(index));
            keep();
            return value;
        }

        @Override
        public void set(int index, Short value) {
            short bits = value;
            memory.putShort(offset(index), bits);
            keep();
        }
    }

    private static final class Characters extends SharedArray<Character> {
        Characters(int length) {
            super(Character.class, length, 2);
        }

        private Characters(SharedArray<Character> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Character> part(int start, int length) {
            return new Characters(this, start, length);
        }

        @Override
        public Character get(int index) {
            char value = memory.getChar(offset(index));
            keep();
            return value;
        }

        @Override
        public void set(int index, Character value) {
            char bits = value;
            memory.putChar(offset(index), bits);
            keep();
        }
    }

    private static final class Integers extends SharedArray<Integer> {
        Integers(int length) {
            super(Integer.class, length, 4);
        }

        private Integers(SharedArray<Integer> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Integer> part(int start, int length) {
            return new Integers(this, start, length);
        }

        @Override
        public Integer get(int index) {
            int value = memory.getInt(offset(index));
            keep();
            return value;
        }

        @Override
        public void set(int index, Integer value) {
            int bits = value;
            memory.putInt(offset(index), bits);
            keep();
        }
    }

    private static final class Longs extends SharedArray<Long> {
        Longs(int length) {
            super(Long.class, length, 8);
        }

        private Longs(SharedArray<Long> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Long> part(int start, int length) {
            return new Longs(this, start, length);
        }

        @Override
        public Long get(int index) {
            long value = memory.getLong(offset(index));
            keep();
            return value;
        }

        @Override
        public void set(int index, Long value) {
            long bits = value;
            memory.putLong(offset(index), bits);
            keep();
        }
    }

    private static final class Floats extends SharedArray<Float> {
        Floats(int length) {
            super(Float.class, length, 4);
        }

        private Floats(SharedArray<Float> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Float> part(int start, int length) {
            return new Floats(this, start, length);
        }

        @Override
        public Float get(int index) {
            float value = memory.getFloat(offset(index));
            keep();
            return value;
        }

        @Override
        public void set(int index, Float value) {
            float bits = value;
            memory.putFloat(offset(index), bits);
            keep();
        }
    }

    private static final class Doubles extends SharedArray<Double> {
        Doubles(int length) {
            super(Double.class, length, 8);
        }

        private Doubles(SharedArray<Double> whole, int start, int length) {
            super(whole, start, length);
        }

        @Override
        protected SharedArray<Double> part(int start, int length) {
            return new Doubles(this, start, length);
        }

        @Override
        public Double get(int index) {
            double value = memory.getDouble(offset(index));
            keep();
            return value;
        }

        @Override
        public void set(int index, Double value) {
            double bits = value;
            memory.putDouble(offset(index), bits);
            keep();
        }
    }
}
