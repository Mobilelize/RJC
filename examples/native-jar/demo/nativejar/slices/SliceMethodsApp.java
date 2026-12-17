package demo.nativejar.slices;

/** Prints mix for a few seeds; the last call overflows repeat's capacity, which panics (native code does not carry the message). */
public final class SliceMethodsApp {
    public static void main(String[] args) {
        StringBuilder text = new StringBuilder();
        for (int seed = 0; seed < 6; seed++) text.append(SliceMethods.mix(seed, seed % 3)).append(' ');
        for (int count = 0; count < 7; count++) text.append(SliceMethods.chunks(count)).append(' ');
        try { SliceMethods.mix(1, -1L); } catch (RuntimeException e) { text.append(e.getClass().getSimpleName()); }
        System.out.println(text);
    }
}
