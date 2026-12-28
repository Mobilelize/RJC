package shapes;

public final class PageMain {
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
        String[] given = {"one", " two ", "\u00e4\u00df", "", "x\ud83d\ude00", "last"};
        for (int n = 0; n < 6; n++) {
            try (Page page = new Page(n)) {
                for (int i = 0; i < given.length; i++) {
                    int at = i;
                    show("add " + n, () -> page.add(given[at], at));
                    show("line " + n, () -> page.line(at));
                }
                show("text", page::text);
                show("names", page::names);
                show("title", page::title);
                show("turned", page::turned);
                show("all", page::all);
                show("cut", () -> { page.cut(3); return page.text(); });
                show("cut", () -> { page.cut(-1); return page.text(); });
                show("add", () -> page.add("end", 0));
            }
        }
    }
}
