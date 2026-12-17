package demo.nativejar.values;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.concurrent.SynchronousQueue;

/** Shared arrays of plain numbers, and one that travels between threads; a plain Java run prints the same. */
public final class SharedNumbersApp {
    private SharedNumbersApp() {}

    public static void main(String[] args) throws Exception {
        var text = new StringBuilder();
        for (int length : new int[] {0, 1, 9, 1000}) {
            try (var bytes = SharedArray.of(byte.class, length); var shorts = SharedArray.of(short.class, length);
                    var chars = SharedArray.of(char.class, length); var ints = SharedArray.of(Integer.class, length);
                    var chosen = SharedArray.of(boolean.class, length); var whole = SharedArray.of(long.class, length);
                    var real = SharedArray.of(double.class, length)) {
                for (int index = 0; index < length; index++) {
                    bytes.set(index, (byte) (index * 7));
                    shorts.set(index, (short) (index * 1001));
                    chars.set(index, (char) (65000 + index));
                    ints.set(index, index * 100_003);
                    chosen.set(index, index % 3 == 0);
                    whole.set(index, index * 1_000_000_007L);
                    real.set(index, index / 8.0);
                }
                for (int turn = 0; turn < 2; turn++) {
                    text.append(SharedNumbers.mix(bytes, shorts, chars, ints)).append(' ')
                            .append(Double.doubleToLongBits(SharedNumbers.choose(chosen, whole, real))).append(' ');
                }
                long sum = 0;
                for (int index = 0; index < length; index++) {
                    sum = sum * 31 + bytes.get(index) + shorts.get(index) + chars.get(index) + ints.get(index) + (chosen.get(index) ? 1 : 0)
                            + whole.get(index) + Double.doubleToLongBits(real.get(index));
                }
                text.append(sum).append('\n');
            }
        }
        handOver(text);
        System.out.print(text);
    }

    /** A worker thread runs native code on arrays that the main thread fills and reads. */
    private static void handOver(StringBuilder text) throws Exception {
        var toWorker = new SynchronousQueue<SharedArray<Float>>();
        var back = new SynchronousQueue<SharedArray<Float>>();
        var worker = new Thread(() -> {
            try {
                for (int round = 0; round < 200; round++) {
                    var values = toWorker.take();
                    values.claim();
                    SharedNumbers.scale(values, 0.5f);
                    values.release();
                    back.put(values);
                }
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            }
        });
        worker.setDaemon(true);
        worker.start();
        try (var first = SharedArray.of(float.class, 1000)) {
            SharedArray<Float> values = first;
            for (int round = 0; round < 200; round++) {
                values.set(round, values.get(round) + round);
                values.release();
                if (round == 0) {
                    text.append(attempt(() -> first.get(0))).append('\n').append(attempt(() -> SharedNumbers.scale(first, 1))).append('\n')
                            .append(attempt(first::release)).append('\n');
                }
                toWorker.put(values);
                values = back.take();
                values.claim();
            }
            text.append(attempt(first::claim)).append('\n');
            float sum = 0;
            for (int index = 0; index < values.length(); index++) sum += values.get(index);
            text.append(Float.floatToIntBits(sum)).append('\n');
        }
    }

    private static String attempt(Runnable action) {
        try {
            action.run();
            return "done";
        } catch (RuntimeException failure) {
            return failure.toString();
        }
    }
}
