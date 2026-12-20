package dev.rjc.runtime.support.hash;

/**
 * SipHash-1-3, the hash of Rust's {@code DefaultHasher} (core/src/hash/sip.rs, 1.94.1): one round for each 8 bytes and three
 * at the end. The bytes count, not how they were divided into writes. Not a Rust item.
 */
public final class Sip13 implements Cloneable {
    private long v0, v1, v2, v3;
    private long tail;              // the bytes not yet hashed, the first in the lowest byte
    private int waiting;            // how many they are, 0 to 7
    private long length;

    public Sip13(long key0, long key1) {
        v0 = key0 ^ 0x736f6d6570736575L;
        v1 = key1 ^ 0x646f72616e646f6dL;
        v2 = key0 ^ 0x6c7967656e657261L;
        v3 = key1 ^ 0x7465646279746573L;
    }

    /** The lowest {@code bytes} bytes of a value, from the lowest on: an integer in little-endian order. */
    public void write(long value, int bytes) {
        long given = bytes == 8 ? value : value & ((1L << 8 * bytes) - 1);
        length += bytes;
        tail |= given << 8 * waiting;
        if (waiting + bytes < 8) {
            waiting += bytes;
            return;
        }
        word(tail);
        int used = 8 - waiting;
        tail = used == 8 ? 0 : given >>> 8 * used;
        waiting = bytes - used;
    }

    private void word(long value) {
        v3 ^= value;
        round();
        v0 ^= value;
    }

    private void round() {
        v0 += v1;
        v2 += v3;
        v1 = Long.rotateLeft(v1, 13) ^ v0;
        v3 = Long.rotateLeft(v3, 16) ^ v2;
        v0 = Long.rotateLeft(v0, 32);
        v2 += v1;
        v0 += v3;
        v1 = Long.rotateLeft(v1, 17) ^ v2;
        v3 = Long.rotateLeft(v3, 21) ^ v0;
        v2 = Long.rotateLeft(v2, 32);
    }

    /** The hash of the bytes so far; more may follow. */
    public long finish() {
        Sip13 end = clone();
        end.word(length << 56 | tail);
        end.v2 ^= 0xff;
        end.round();
        end.round();
        end.round();
        return end.v0 ^ end.v1 ^ end.v2 ^ end.v3;
    }

    @Override public Sip13 clone() {
        try {
            return (Sip13) super.clone();
        } catch (CloneNotSupportedException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
