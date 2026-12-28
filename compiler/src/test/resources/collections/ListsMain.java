public final class ListsMain {
    interface Run { long run(); }
    static void show(String name, Run run) {
        try { System.out.println(name + " " + run.run()); } catch (Throwable thrown) { System.out.println(name + " " + thrown); }
    }
    public static void main(String[] args) {
        for (int x : new int[] {2, 3, 5, 12, 200}) { int n = x;
            show("basics " + n, () -> Lists.basics(n)); show("several " + n, () -> Lists.several(n)); show("functions " + n, () -> Lists.functions(n));
            show("statics " + n, () -> Lists.statics(n)); show("iterators " + n, () -> Lists.iterators(n)); show("kinds " + n, () -> Lists.kinds(n / 2.0)); show("loops " + n, () -> Lists.loops(n)); }
        for (int which = 0; which < 26; which++) for (int x : new int[] {-1, 3, 7}) { int w = which, n = x; show("wrong " + w + " " + n, () -> Lists.wrong(w, n)); }
    }
}
