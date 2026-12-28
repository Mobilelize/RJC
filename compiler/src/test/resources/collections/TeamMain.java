package shapes;

public final class TeamMain {
    interface Run { Object run(); }

    static void show(String name, Run run) {
        String said;
        try {
            said = String.valueOf(run.run());
        } catch (Throwable thrown) {
            said = thrown.getClass().getName();
        }
        StringBuilder text = new StringBuilder(name).append(' ');
        for (char c : said.toCharArray()) if (c >= 32 && c < 127) text.append(c); else text.append("\\u").append(Integer.toHexString(c));
        System.out.println(text);
    }

    public static void main(String[] args) {
        for (int n = -1; n < 6; n++) {
            int m = n;
            show("joined " + n, () -> Team.joined(m));
            show("ordered " + n, () -> Team.ordered(Math.max(m, 0)));
            show("kept " + n, () -> Team.kept(m));
        }
        for (String names : new String[] {"ann", "bob, ann,cid", "", "x,x,x,y,x", "\u00e4a,\ud83d\ude00,z\u00df,ann,ann", "one,two,three,four,five,six,seven,eight,nine,ten,eleven,twelve,thirteen"}) {
            show("best", () -> Team.best(names));
            show("counted", () -> Team.counted(names));
            show("sorted", () -> Team.sorted(names));
            for (int n = -1; n < 8; n++) {
                int m = n;
                show("pairs " + n, () -> Team.pairs(names, m));
                show("array " + n, () -> Team.array(names, m));
            }
        }
    }
}
