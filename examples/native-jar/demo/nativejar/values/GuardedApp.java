package demo.nativejar.values;

public final class GuardedApp {
    public static void main(String[] a) {
        for (int n = 0; n < 8; n++) {
            int m = n;
            show(() -> {
                Guarded s = new Guarded(m);
                String t = "";
                for (int at = -1; at < 7; at++) t += s.add(at, at * 3 + 5) + " ";
                try {
                    s.add(1, -4);
                } catch (IllegalStateException e) { t += e.getMessage(); }
                for (int by = 2; by >= 0; by--) {
                    t += " m" + s.mapped(by);
                    try { t += " s" + s.sum(by); } catch (ArithmeticException e) { t += e.getMessage(); }
                }
                s.add(0, Integer.MAX_VALUE); s.add(0, Integer.MAX_VALUE);
                return t + " " + s.mapped(1) + " " + s.sum(1);
            });
        }
    }
    static void show(java.util.function.Supplier<Object> s) {
        try { System.out.println(s.get()); } catch (RuntimeException | Error e) { System.out.println(e); }
    }
}
