package demo.forest;

import dev.rjc.rust.Panic;
import dev.rjc.rust.RustException;
import dev.rjc.rust.core.option.Option;
import java.util.Arrays;

/** Calls a Rust source of several files. Tree is a record and Kind and Season are enums that RJC made of its types. */
public final class ForestApp {
    private ForestApp() {}

    public static void main(String[] args) {
        Tree oak = Forest.plant("Ōak 🌳", Kind.OAK, new double[] {1.5, 2});
        show(oak);
        Tree older = Forest.grown(oak, 0.25);
        show(older);
        show(Forest.grown(older, 1));
        Tree pine = Forest.seeded(Forest.plant("pine", Kind.PINE, new double[0]), 2);
        System.out.println(Forest.count(Forest.seeded(pine, 3)) + " " + pine.seeds()[1].name() + " " + pine.seeds()[0].kind());

        System.out.println(Forest.tallest(new Tree[] {pine, oak, older}).unwrap().rings() + " " + Forest.tallest(new Tree[] {pine}).isSome());
        System.out.println(Forest.find(new Tree[] {pine, oak}, "pine").seeds().length);
        fails(() -> Forest.find(new Tree[] {pine}, "elm"));

        System.out.println(Arrays.toString(Forest.known()));
        System.out.println(Forest.next(Season.SPRING) + " " + Forest.next(Season.AUTUMN) + " " + Forest.months(Season.DEEP_WINTER));
        System.out.println(Forest.season("winter") + " " + Arrays.toString(Forest.seasons()));
        fails(() -> Forest.season("rain"));
        System.out.println(Forest.leafColor(Kind.OAK, Season.AUTUMN) + " " + Forest.leaves(10));
        fails(() -> Forest.leafColor(Kind.OAK, Season.DEEP_WINTER));

        System.out.println(Forest.joined(new String[] {"a", "é", ""}, Option.some("-")) + " " + Forest.joined(new String[] {"a", "b"}, Option.none()));
        System.out.println(Arrays.toString(Forest.flags(3)) + " " + Arrays.toString(Forest.letters("a🌳")));
        System.out.println(Arrays.deepToString(Forest.rows(new long[] {0, 3})));
        fails(() -> Forest.plant("\ud800", Kind.OAK, new double[0]));
        fails(() -> Forest.count(new Tree("x", Kind.OAK, new double[0], Option.none(), -1, new Tree[0])));
    }

    private static void show(Tree tree) {
        System.out.println(tree.name() + " " + tree.kind() + " " + Arrays.toString(tree.heights()) + " " + tree.nickname() + " " + tree.rings() + " " + tree.seeds().length);
    }

    private static void fails(Runnable call) {
        try {
            call.run();
            System.out.println("no failure");
        } catch (Panic | RustException | IllegalArgumentException failure) {
            System.out.println(failure.getClass().getSimpleName() + ": " + failure.getMessage());
        }
    }
}
