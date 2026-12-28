package shapes;

public final class MapsMain {
    interface Run { Object run(); }

    static void show(String name, Run run) {
        try {
            StringBuilder shown = new StringBuilder();
            for (char unit : String.valueOf(run.run()).toCharArray()) shown.append(unit < 127 ? "" + unit : "\\u" + Integer.toHexString(unit));
            System.out.println(name + " " + shown);
        } catch (Throwable thrown) {
            String message = thrown instanceof NullPointerException ? "" : " " + thrown.getMessage();
            System.out.println(name + " " + thrown.getClass().getName() + message);
        }
    }

    public static void main(String[] args) {
        for (int n : new int[] {0, 1, 5, 12, 13, 40, 200, 3000}) {
            for (int kind = 0; kind < 4; kind++) {
                int k = kind;
                show("basics " + k + " " + n, () -> Maps.basics(k, n));
                show("views " + k + " " + n, () -> Maps.views(k, n));
            }
            for (int at : new int[] {-1, 0, 77, 5000, 9000}) show("sorted " + n, () -> Maps.sorted(n, at));
            show("sets " + n, () -> Maps.sets(n));
            show("queues " + n, () -> Maps.queues(n));
            show("texts " + n, () -> Maps.texts("k", n));
            show("texts " + n, () -> Maps.texts("ü", n));
            show("records " + n, () -> Maps.records(Math.min(n, 40)));
        }
        for (int n = 0; n < 110; n++) {
            int count = n;
            show("copies " + n, () -> Maps.copies(count));
        }
        for (int which = 0; which < 22; which++) {
            int w = which;
            for (int x : new int[] {-1, 0, 1, 3, 5}) show("wrong " + w + " " + x, () -> Maps.wrong(w, x));
        }
    }
}
