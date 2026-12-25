package demo.bench;

import dev.rjc.runtime.NativeObject;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecI64;
import dev.rjc.rust.core.fmt.Fmt;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.str.iter.StrLines;
import dev.rjc.rust.core.str.iter.StrSplit;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;
import dev.rjc.rust.std.collections.hash_map.HashMapIter;
import dev.rjc.rust.std.fs.File;
import dev.rjc.rust.std.io.BufReader;

/**
 * The sums of a file of orders, "customer,product,quantity,cents" in each line, and a report of them. Compiled by javac this is RJC on the
 * JVM; packaged, a native object. OrdersApp has the program around it and the same work with Java's classes, orders.rs in Rust.
 */
public final class Orders implements NativeObject {
    /** Hundredths that each product costs, from the program's settings. */
    private final VecI32 percent;
    private final HashMapI32<Long> customers;
    private final VecI64 products;
    private long lines;
    private long wrong;

    public Orders(int products) {
        this.percent = new VecI32();
        this.customers = new HashMapI32<Long>();
        this.products = new VecI64();
        for (int product = 0; product < products; product++) {
            this.percent.push(100);
            this.products.push(0L);
        }
        lines = 0;
        wrong = 0;
    }

    public void prices(SliceI32 percent) {
        for (int product = 0; product < (int) percent.len(); product++) this.percent.asMutSlice().set(product, percent.index(product));
    }

    /** One line without its end. */
    public void line(String text) {
        add(text);
    }

    /** Several lines. */
    public void chunk(String text) {
        StrLines lines = Str.lines(text);
        for (Option<String> line = lines.next(); line.isSome(); line = lines.next()) add(line.unwrap());
    }

    public void file(String path) {
        BufReader<File> reader = new BufReader<>(File.open(path).unwrap());
        RustString line = new RustString();
        while (reader.readLine(line).unwrap() != 0) {
            add(Str.trimEnd(line.asStr()));
            line.clear();
        }
        Mem.drop(reader);
    }

    private void add(String line) {
        lines = lines + 1;
        int customer = -1, product = -1, quantity = -1, cents = -1, count = 0;
        StrSplit fields = Str.splitChar(line, ',');
        for (Option<String> field = fields.next(); field.isSome(); field = fields.next()) {
            int value = I32.fromStr(field.unwrap()).unwrapOr(-1);
            if (count == 0) customer = value;
            else if (count == 1) product = value;
            else if (count == 2) quantity = value;
            else cents = value;
            count++;
        }
        if (count != 4 || customer < 0 || product < 0 || quantity < 0 || cents < 0 || product >= percent.len()) {
            wrong = wrong + 1;
            return;
        }
        long sum = (long) quantity * cents * percent.asSlice().index(product) / 100;
        customers.insert(customer, customers.get(customer).unwrapOr(0L) + sum);
        long total = products.asSlice().index(product) + sum;
        products.asMutSlice().set(product, total);
    }

    /** The best customers, then every product. */
    public String report(int best) {
        VecI64 order = new VecI64();
        HashMapIter<Integer, Long> sums = customers.iter();
        for (Option<Tuple2<Integer, Long>> sum = sums.next(); sum.isSome(); sum = sums.next()) {
            order.push(sum.unwrap()._1() * 1_000_000 + (999_999 - sum.unwrap()._0()));
        }
        order.asMutSlice().sortUnstable();
        RustString text = new RustString();
        RustString head = Fmt.format("{} lines, {} wrong, {} customers\n", lines, wrong, customers.len());
        text.pushStr(head.asStr());
        for (int place = 1; place <= best && place <= order.len(); place++) {
            long held = order.asSlice().index(order.len() - place);
            RustString row = Fmt.format("{:>3}. customer {:>6} {:>12}\n", place, 999_999 - held % 1_000_000, held / 1_000_000);
            text.pushStr(row.asStr());
        }
        for (int product = 0; product < products.len(); product++) {
            RustString line = Fmt.format("product {:03} {:>14}\n", product, products.asSlice().index(product));
            text.pushStr(line.asStr());
        }
        return text.asStr();
    }
}
