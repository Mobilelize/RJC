package shapes;

public final class NullsMain {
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
        for (int n : new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 11, 14, 17, 20, 23, 26, 29, 33, 40, 60, 100}) {
            int c = n;
            show("nulls " + n, () -> Nulls.nulls(c));
            show("unboxes " + n, () -> Nulls.unboxes(c));
            show("unset " + n, () -> Nulls.unset(c));
            show("kinds " + n, () -> Nulls.kinds(c));
            show("steps " + n, () -> Nulls.steps(c));
            show("tested " + n, () -> Nulls.tested(c));
            show("moves " + n, () -> Nulls.moves(Math.min(c, 20)));
        }
    }
}
