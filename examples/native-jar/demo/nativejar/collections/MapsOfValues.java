package demo.nativejar.collections;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapU32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;

/** Maps whose values are collections and Strings: grouped values, read by get and changed by getMut and entry. */
public final class MapsOfValues {
    private MapsOfValues() {}

    /** The numbers by their remainder, each group a vector. */
    public static long grouped(int count, int by) {
        BTreeMapU32<VecI32> groups = new BTreeMapU32<>();
        for (int value = 0; value < count; value++) groups.entry(value % by).orInsert(new VecI32()).get().push(value * 3);
        long sum = groups.len();
        for (int key = 0; key < by; key++) {
            Option<VecI32> found = groups.get(key);
            if (found.isSome()) {
                VecI32 group = found.unwrap();
                sum = sum * 31 + group.len() * 1000 + group.asSlice().iter().fold(0, (total, v) -> total + v);
            }
        }
        return sum;
    }

    public static long changed(int x) {
        HashMapI32<VecI32> map = new HashMapI32<>();
        VecI32 first = new VecI32();
        first.push(x);
        map.insert(1, first);
        VecI32 second = new VecI32();
        Option<VecI32> before = map.insert(2, second);
        map.getMut(1).unwrap().get().push(x + 1);
        long size = map.get(1).unwrap().len();
        Option<VecI32> old = map.insert(1, new VecI32());
        VecI32 gone = old.unwrap();
        VecI32 taken = map.remove(2).unwrap();
        HashMapI32<VecI32> copy = map.clone();
        boolean same = copy.eq(map);
        copy.entry(7).orInsert(gone).get().push(5);
        return size * 1000 + taken.len() * 100 + (before.isNone() ? 10 : 0) + (same && copy.ne(map) ? 1 : 0) + copy.get(7).unwrap().len() * 10_000 + (map.get(9).isNone() ? 100_000 : 0);
    }

    /** Values that the iterators give: as places, and moved out. */
    public static long walked(int count) {
        BTreeMapU32<RustString> names = new BTreeMapU32<>();
        for (int index = 0; index < count; index++) {
            RustString name = new RustString();
            for (int i = 0; i <= index % 4; i++) name.push('a' + i);
            names.insert(index * 7 % 11, name);
        }
        names.valuesMut().forEach(name -> name.get().push('!'));
        names.retain((key, name) -> key != 7);
        long sum = names.clone().intoValues().fold(0L, (total, name) -> total * 7 + name.len());
        var items = names.intoIter();
        while (true) {
            var item = items.next();
            if (item.isNone()) return sum;
            var pair = item.unwrap();
            sum += pair._0() * pair._1().len();
        }
    }

    public static long sets(int x) {
        BTreeMapU32<BTreeSetI32> map = new BTreeMapU32<>();
        for (int i = 0; i < 6; i++) map.entry(i % 2).orInsertWith(() -> new BTreeSetI32()).get().insert(x / (i + 1));
        Place<BTreeSetI32> odd = map.getMut(1).unwrap();
        odd.get().insert(99);
        return map.get(0).unwrap().len() * 100 + map.get(1).expect("odd").len();
    }

    /** Values that the iterators lend: read in lambdas, in locals and in pairs. */
    public static long read(int count) {
        BTreeMapU32<VecI32> map = new BTreeMapU32<>();
        for (int value = 0; value < count; value++) map.entry(value * 5 % 4).orInsert(new VecI32()).get().push(value - 3);
        long sum = map.values().fold(1L, (total, group) -> total * 11 + group.len());
        sum = sum * 3 + map.iter().filter(pair -> pair._1().len() > 1).map(pair -> pair._0() * 10 + (int) pair._1().len()).fold(0, (total, v) -> total * 7 + v);
        sum = sum * 3 + map.values().enumerate().rev().take(2L).map(pair -> pair._0() * pair._1().asSlice().iter().fold(0L, (total, v) -> total + v)).fold(0L, (total, v) -> total * 5 + v);
        var items = map.iter();
        while (true) {
            var item = items.next();
            if (item.isNone()) break;
            var pair = item.unwrap();
            VecI32 group = pair._1();
            sum = sum * 3 + pair._0() + group.len();
        }
        Option<VecI32> longest = map.values().maxByKey(group -> group.len());
        if (longest.isSome()) sum = sum * 3 + longest.unwrap().clone().len();
        Option<VecI32> most = map.values().max();
        if (most.isSome()) sum = sum * 3 + most.unwrap().len();
        HashMapI32<RustString> names = new HashMapI32<>();
        for (int i = 0; i < count; i++) {
            RustString name = new RustString();
            name.push('a' + i % 5);
            names.insert(i, name);
        }
        return sum * 3 + names.values().filter(name -> name.len() == 1).count() + (names.iter().all(pair -> pair._1().len() == 1) ? 1 : 0)
                + (map.values().any(group -> group.isEmpty()) ? 100 : 0);
    }
}
