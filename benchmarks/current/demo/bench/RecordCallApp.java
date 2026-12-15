package demo.bench;

/** Times RecordCall: ns per call. */
public final class RecordCallApp {
    private RecordCallApp() {}

    private interface Work {
        float run(int call);
    }

    private static double time(Work work) {
        double best = Double.MAX_VALUE;
        float sink = 0;
        for (int round = 0; round < 25; round++) {
            long start = System.nanoTime();
            for (int call = 0; call < 200_000; call++) sink += work.run(call);
            if (round > 6) best = Math.min(best, (System.nanoTime() - start) / 200_000.0);
        }
        if (sink == 1) System.out.print("");
        return best;
    }

    public static void main(String[] args) {
        double record = Double.MAX_VALUE;
        double number = Double.MAX_VALUE;
        double small = Double.MAX_VALUE;
        for (int turn = 0; turn < 3; turn++) {
            number = Math.min(number, time(call -> RecordCall.one(call, call)));
            record = Math.min(record, time(call -> RecordCall.make(call, call).z()));
            small = Math.min(small, time(call -> RecordCall.hit(call, call).x()));
        }
        System.out.printf("record %.1f small record %.1f number %.1f ns/call%n", record, small, number);
    }
}
