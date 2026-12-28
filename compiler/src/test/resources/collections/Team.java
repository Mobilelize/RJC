package shapes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Records that hold Strings. */
public final class Team {
    record Player(String name, int score) {
        Player plus(int more) { return new Player(name, score + more); }
        String label() { return name + ":" + score; }
        boolean named(String other) { return name.equals(other); }
    }

    record Pair(Player first, Player second, String note) { }

    record Word(String text) implements Comparable<Word> {
        @Override public int compareTo(Word other) { return text.compareTo(other.text); }
    }

    private static Player best(List<Player> all) {
        Player most = new Player("nobody", -1000);
        for (Player p : all) if (p.score() > most.score()) most = p;
        return most;
    }

    private static List<Player> made(String names) {
        List<Player> all = new ArrayList<>();
        int score = 3;
        for (String name : names.split(",")) {
            score = score * 7 % 31;
            all.add(new Player(name.trim(), score));
        }
        return all;
    }

    public static String best(String names) {
        List<Player> all = made(names);
        Player p = best(all);
        String first = all.get(0).name();
        String name = p.name();
        p = p.plus(5);
        name += "!";
        return p.label() + first + name + p.name().length() + p.named("ann") + all.size();
    }

    public static String pairs(String names, int n) {
        List<Player> all = made(names);
        Player a = all.get(0), b = all.get(all.size() - 1), old = a;
        Pair pair = new Pair(a, b, "note" + n);
        for (int i = 0; i < n; i++) { Player t = a; a = b.plus(i); b = t; }
        pair = new Pair(b, pair.first(), pair.note() + pair.second().name());
        return pair.first().label() + pair.second().name() + pair.note() + old.name() + a.label() + pair.equals(new Pair(b, old, "x")) + old.equals(pair.second());
    }

    public static String counted(String names) {
        Map<Player, Integer> seen = new HashMap<>();
        Map<String, Player> byName = new HashMap<>();
        for (Player p : made(names)) {
            seen.merge(new Player(p.name(), p.score() % 2), 1, Integer::sum);
            byName.put(p.name(), p);
        }
        StringBuilder out = new StringBuilder();
        for (Map.Entry<Player, Integer> e : seen.entrySet()) out.append(e.getKey().name()).append(e.getKey().score()).append('=').append(e.getValue()).append(' ');
        for (Player p : byName.values()) out.append(p.label()).append(' ');
        Player ann = byName.get("ann");
        return out + (ann == null ? "no ann" : ann.label());
    }

    public static String sorted(String names) {
        List<Player> all = made(names);
        all.sort((x, y) -> x.name().compareTo(y.name()));
        List<Word> words = new ArrayList<>();
        for (Player p : all) words.add(new Word(p.name() + p.score()));
        java.util.Collections.sort(words);
        String out = "";
        for (Player p : all) out += p.name() + p.score() + " ";
        for (Word w : words) out += w.text() + " ";
        return out;
    }

    public static String array(String names, int n) {
        List<Player> all = made(names);
        Player[] row = new Player[] {all.get(0), all.get(all.size() - 1), new Player("x" + n, n)};
        Player t = row[0];
        row[0] = row[n];
        row[n] = t;
        return row[0].name() + row[1].label() + row[2].name() + t.name() + row[0].hashCode() + row[1].toString();
    }

    record Task(String name, int rank, Kind kind) { }

    enum Kind { RED, BLUE }

    record Half(String text, double value, char sign, boolean on) { }

    record Whole(Half half, long size) { }

    public static String joined(int x) {
        Half half = new Half("a", x / 3.0, (char) (65 + x), x > 1);
        Map<Integer, Half> found = new HashMap<>();
        found.put(1, half);
        Half maybe = found.get(x);
        Kind kind = Kind.values()[x & 1];
        StringBuilder out = new StringBuilder().append(kind).append(half).append(maybe).insert(0, kind);
        out.append(String.valueOf(kind)).append(String.format("%s|%5s|%s", kind, Kind.RED, x)).append(kind.toString().length());
        return out + "is " + half + new Whole(half, x) + half.hashCode() + maybe + (maybe == null);
    }

    public static String ordered(int x) {
        PriorityQueue<Task> open = new PriorityQueue<>(Comparator.comparingInt(Task::rank).thenComparing(Task::name));
        for (int i = 0; i < 6; i++) open.add(new Task("t" + i, i * x % 4, Kind.values()[i % 2]));
        StringBuilder out = new StringBuilder();
        while (!open.isEmpty()) {
            Task task = open.poll();
            out.append(task.name()).append(task.rank()).append(task.kind()).append(task.equals(new Task("t1", x, Kind.BLUE)));
        }
        return out.toString();
    }

    public static String kept(int x) {
        Player a = new Player("a", 1), b = new Player("b", 2), c = x > 1 ? a : b;
        if (x == 3) c = new Player(c.name() + a.name(), 9);
        String name = c.name();
        c = b;
        Player[] row = new Player[] {a, new Player("m", x), b};
        String first = row[0].name();
        row[0] = row[1];
        List<Player> all = new ArrayList<>(List.of(a, b, c));
        all.removeIf(p -> p.name().equals("a"));
        all.replaceAll(p -> new Player(p.name() + "+", p.score()));
        return name + c.name() + first + row[0].name() + all.size() + all.get(0).name() + all.contains(new Player("b+", 2)) + (x > 0 ? a : c).name();
    }
}
