package demo.nativejar.calls;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

public final class CallsApp {
    private CallsApp() {}

    public static void main(String[] args) {
        if (args.length > 0) {
            misuse();
            return;
        }
        System.out.println("primitives " + Calls.primitives(true, (byte) 127, (short) -32768, '\uffff', Integer.MIN_VALUE, Long.MIN_VALUE, 1.5f, -0.1)
                + " " + Calls.primitives(false, (byte) -1, (short) 7, 'a', 12, 1L << 40, Float.MIN_VALUE, 1e10));
        StringBuilder longer = new StringBuilder();
        for (int index = 0; index < 30000; index++) longer.append((char) ('a' + index % 26)).append('\u00e9').append("\ud83d\ude00");
        System.out.println("texts " + Calls.greeting("Ada", 3) + " " + ascii(Calls.greeting("\u0000\u00e9\u4e2d\ud83d\ude00", 2)) + " " + Calls.greeting("x", 5)
                + " " + Calls.greeting(longer.toString(), 4).hashCode() + " " + Calls.greeting("small", 1) + " " + Game.SAID.toString().hashCode());
        System.out.println("sum " + Calls.sum(100000));
        Game.SAID.setLength(0);
        for (int kind = 0; kind < 6; kind++) {
            try {
                System.out.println("returned " + Calls.guarded(kind));
            } catch (Throwable thrown) {
                System.out.println("thrown " + ascii(thrown.toString()) + (thrown.getCause() == null ? "" : " because " + thrown.getCause()));
            }
        }
        System.out.println("said " + Game.SAID);
        System.out.println("down " + Calls.down(50));
        try {
            System.out.println("no end " + Calls.forever(0));
        } catch (StackOverflowError expected) {
            System.out.println("no end: " + expected.getClass().getName());
        }
        System.out.println("down again " + Calls.down(20));
        int[] from = new int[300];
        for (int index = 0; index < from.length; index++) from[index] = index * 7;
        int[] to = new int[300];
        System.out.println("arrays " + Calls.arrays(SliceI32.of(from), SliceMutI32.of(to)) + " " + java.util.Arrays.hashCode(to));
        System.out.println("place " + Calls.place(4, 1.5, 0.25));
        try (Counter counter = new Counter(4)) {
            System.out.println("counter " + counter.add(5) + " " + counter.add(-3) + " " + counter.total());
        }
        try (SharedArray<Integer> values = SharedArray.of(Integer.class, 10)) {
            for (int index = 0; index < values.length(); index++) values.set(index, index);
            System.out.println("shared " + Calls.shared(values) + " " + values.get(9));
        }
    }

    private static String ascii(String text) {
        StringBuilder shown = new StringBuilder();
        for (char unit : text.toCharArray()) shown.append(unit >= ' ' && unit < 127 ? String.valueOf(unit) : "<" + (int) unit + ">");
        return shown.toString();
    }

    /** Java that runs inside a native call cannot use what that call works on. Afterwards everything is as before. */
    private static void misuse() {
        for (int kind = 1; kind <= 8; kind++) {
            Counter counter = new Counter(1);
            SharedArray<Integer> values = SharedArray.of(Integer.class, 3);
            try {
                if (kind <= 3) Game.counter = counter;
                else Game.numbers = values;
                Game.misuse = kind;
                System.out.println(kind + " " + (kind <= 3 ? counter.add(1) : Calls.shared(values)));
            } catch (RuntimeException thrown) {
                System.out.println(kind + " " + thrown);
            }
            Game.counter = null;
            Game.numbers = null;
            Game.misuse = 0;
            values.set(1, 5);
            System.out.println("then " + (counter.total() > 0) + " " + (Calls.shared(values) > 0));
            counter.close();
            values.close();
        }
    }
}
