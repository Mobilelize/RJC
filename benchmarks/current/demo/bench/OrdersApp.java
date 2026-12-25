package demo.bench;

import dev.rjc.rust.primitive.slice.SliceI32;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The program around Orders: {@code make <file> <lines>} writes the orders; {@code once <form> <file>} makes one report, as a program that
 * starts for it does; {@code time <form> <file>} repeats it. Forms: java, file, chunk, line.
 */
public final class OrdersApp {
    private static final int PRODUCTS = 200, CUSTOMERS = 50_000, CHUNK = 1000;

    private OrdersApp() {}

    /** The program's own rule, in Java: every seventh product is cheaper, some cost more. */
    private static int[] percent() {
        Map<Integer, Integer> special = new HashMap<>();
        for (int product = 0; product < PRODUCTS; product += 7) special.put(product, 85);
        special.put(13, 120);
        int[] percent = new int[PRODUCTS];
        for (int product = 0; product < PRODUCTS; product++) percent[product] = special.getOrDefault(product, 100);
        return percent;
    }

    private static void make(Path file, int lines) throws IOException {
        long next = 1;
        StringBuilder text = new StringBuilder();
        for (int line = 0; line < lines; line++) {
            next = next * 6364136223846793005L + 1442695040888963407L;
            long bits = next >>> 20;
            if (line % 10_007 == 5) text.append("not an order\n");
            else text.append(bits % CUSTOMERS).append(',').append((bits >>> 16) % PRODUCTS).append(',').append(1 + (bits >>> 24) % 9).append(',')
                    .append(99 + (bits >>> 28) % 20_000).append('\n');
        }
        Files.write(file, text.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String native_(String form, String file) throws IOException {
        try (Orders orders = new Orders(PRODUCTS)) {
            orders.prices(SliceI32.of(percent()));
            if (form.equals("file")) {
                orders.file(file);
                return orders.report(10);
            }
            try (BufferedReader in = Files.newBufferedReader(Paths.get(file))) {
                if (form.equals("line")) {
                    for (String line = in.readLine(); line != null; line = in.readLine()) orders.line(line);
                } else {
                    StringBuilder chunk = new StringBuilder();
                    int held = 0;
                    for (String line = in.readLine(); line != null; line = in.readLine()) {
                        chunk.append(line).append('\n');
                        if (++held == CHUNK) {
                            orders.chunk(chunk.toString());
                            chunk.setLength(0);
                            held = 0;
                        }
                    }
                    orders.chunk(chunk.toString());
                }
            }
            return orders.report(10);
        }
    }

    private static int number(String line, int from, int to) {
        try {
            return Integer.parseInt(line.substring(from, to));
        } catch (NumberFormatException wrong) {
            return -1;
        }
    }

    private static String java(String file) throws IOException {
        int[] percent = percent();
        Map<Integer, Long> customers = new HashMap<>();
        long[] products = new long[PRODUCTS];
        long lines = 0, wrong = 0;
        try (BufferedReader in = Files.newBufferedReader(Paths.get(file))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                lines++;
                int first = line.indexOf(','), second = line.indexOf(',', first + 1), third = line.indexOf(',', second + 1);
                if (first < 0 || second < 0 || third < 0 || line.indexOf(',', third + 1) >= 0) {
                    wrong++;
                    continue;
                }
                int customer = number(line, 0, first), product = number(line, first + 1, second), quantity = number(line, second + 1, third);
                int cents = number(line, third + 1, line.length());
                if (customer < 0 || product < 0 || quantity < 0 || cents < 0 || product >= PRODUCTS) {
                    wrong++;
                    continue;
                }
                long sum = (long) quantity * cents * percent[product] / 100;
                customers.merge(customer, sum, Long::sum);
                products[product] += sum;
            }
        }
        long[] order = new long[customers.size()];
        int count = 0;
        for (Map.Entry<Integer, Long> entry : customers.entrySet()) order[count++] = entry.getValue() * 1_000_000 + (999_999 - entry.getKey());
        Arrays.sort(order);
        StringBuilder text = new StringBuilder();
        text.append(lines).append(" lines, ").append(wrong).append(" wrong, ").append(customers.size()).append(" customers\n");
        for (int place = 1; place <= 10 && place <= count; place++) {
            long held = order[count - place];
            text.append(String.format(Locale.ROOT, "%3d. customer %6d %12d\n", place, 999_999 - held % 1_000_000, held / 1_000_000));
        }
        for (int product = 0; product < PRODUCTS; product++) text.append(String.format(Locale.ROOT, "product %03d %14d\n", product, products[product]));
        return text.toString();
    }

    private static String report(String form, String file) throws IOException {
        return form.equals("java") ? java(file) : native_(form, file);
    }

    public static void main(String[] args) throws IOException {
        if (args[0].equals("make")) {
            make(Paths.get(args[1]), Integer.parseInt(args[2]));
        } else if (args[0].equals("once")) {
            System.out.print(report(args[1], args[2]));
        } else {
            long lines = Files.lines(Paths.get(args[2])).count(), end = System.nanoTime() + 4_000_000_000L;
            String text = "";
            while (System.nanoTime() < end) text = report(args[1], args[2]);
            ArrayList<Double> rounds = new ArrayList<>();
            while (rounds.size() < 15) {
                long start = System.nanoTime();
                text = report(args[1], args[2]);
                rounds.add((System.nanoTime() - start) / (double) lines);
            }
            Collections.sort(rounds);
            System.out.println(args[1] + " " + lines + " " + String.format(Locale.ROOT, "%.1f", rounds.get(7)) + " " + text.hashCode());
        }
    }
}
