package dev.rjc.compiler.ir;

/** Storage identified by an owner, optionally narrowed to a proven integer slot. */
public sealed interface OwnershipPlace permits OwnershipPlace.Whole, OwnershipPlace.IntSlot {
    String base();

    record Whole(String base) implements OwnershipPlace {
        public Whole { requireBase(base); }
    }

    record IntSlot(String base, long byteSize, long byteOffset) implements OwnershipPlace {
        public IntSlot {
            requireBase(base);
            if (!fits(byteSize, byteOffset)) {
                throw new IllegalArgumentException("int slot must be aligned and inside the buffer");
            }
        }

        public static boolean fits(long byteSize, long byteOffset) {
            return byteSize >= Integer.BYTES && byteSize % Integer.BYTES == 0
                    && byteOffset >= 0 && byteOffset % Integer.BYTES == 0
                    && byteOffset <= byteSize - Integer.BYTES;
        }
    }

    default boolean overlaps(OwnershipPlace other, boolean unknownBasesMayOverlap) {
        if (!base().equals(other.base())) return unknownBasesMayOverlap;
        if (this instanceof IntSlot left && other instanceof IntSlot right && left.byteSize() == right.byteSize()) {
            return left.byteOffset() == right.byteOffset();
        }
        return true;
    }

    default boolean overlapsWhole(String owner, boolean unknownBasesMayOverlap) {
        return unknownBasesMayOverlap || base().equals(owner);
    }

    private static void requireBase(String base) {
        if (base == null || base.isBlank()) throw new IllegalArgumentException("place base must not be null or blank");
    }
}
