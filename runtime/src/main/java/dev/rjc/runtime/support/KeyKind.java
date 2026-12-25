package dev.rjc.runtime.support;

/**
 * The Java class of a collection's integer keys, which the tables hold as {@code long}. A switch and no function object: walks over
 * maps of several key types share their code, where a call of one of many functions costs more than making the key.
 */
public final class KeyKind<K> {
    public static final KeyKind<Byte> BYTE = new KeyKind<>(0);
    public static final KeyKind<Short> SHORT = new KeyKind<>(1);
    /** Rust's u16. */
    public static final KeyKind<Character> CHAR = new KeyKind<>(2);
    public static final KeyKind<Integer> INT = new KeyKind<>(3);
    public static final KeyKind<Long> LONG = new KeyKind<>(4);

    private final int kind;

    private KeyKind(int kind) {
        this.kind = kind;
    }

    /** The key of its value, whose higher bits are not looked at. */
    @SuppressWarnings("unchecked")
    public K boxed(long key) {
        switch (kind) {
            case 0: return (K) (Object) (byte) key;
            case 1: return (K) (Object) (short) key;
            case 2: return (K) (Object) (char) key;
            case 3: return (K) (Object) (int) key;
            default: return (K) (Object) key;
        }
    }

    /** Whether it can be a key: Character is no Number. */
    public static boolean isKey(Object key) {
        return key instanceof Number || key instanceof Character;
    }

    public static long number(Object key) {
        return key instanceof Character ? (Character) key : ((Number) key).longValue();
    }
}
