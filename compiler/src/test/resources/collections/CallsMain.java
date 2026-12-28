package shapes;

public final class CallsMain {
    interface Run { Object run(); }
    static void show(String name, Run run) {
        try { System.out.println(name + " " + run.run()); } catch (Throwable thrown) { System.out.println(name + " " + thrown); }
    }
    public static void main(String[] args) throws Exception {
        for (int x = 0; x < 12; x++) {
            int n = x;
            show("all", () -> Calls.all(n)); show("pick", () -> Calls.pick(n) + " " + Calls.pick(n, 4) + " " + Calls.pick(n + 0.5) + " " + Calls.pick(Calls.Op.MUL) + Calls.pick(Calls.Op.LEAF, 1, 2));
            show("many", () -> Calls.many(n)); show("total", () -> Calls.total() + Calls.total(n) + Calls.total(n, 2, 3));
            show("fib", () -> Calls.fib(n * 2)); show("gcd", () -> Calls.gcd(n * 84L, 630)); show("even", () -> Calls.isEven(n));
            show("grow", () -> Calls.grow(2, n)); show("towers", () -> Calls.towers(n)); show("sorted", () -> Calls.sorted(n * 100));
        }
        show("deep", () -> Calls.deep(0)); show("caught", () -> Calls.caught(0)); show("fib", () -> Calls.fib(20));
        for (long size : new long[] {256 << 10, 512 << 10, 8 << 20}) {
            var thread = new Thread(null, () -> { show("deep", () -> Calls.deep(0)); show("caught", () -> Calls.caught(1)); show("fib", () -> Calls.fib(15)); }, "small", size);
            thread.start();
            thread.join();
        }
    }
}
