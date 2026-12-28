package shapes;

public final class RecordsMain {
    interface Run { Object run(); }
    static void show(String name, Run run) {
        try { System.out.println(name + " " + run.run()); } catch (Throwable thrown) { System.out.println(name + " " + thrown); }
    }
    public static void main(String[] args) {
        for (int x = 2; x < 40; x++) {
            int n = x;
            show("lists " + n, () -> Records.lists(n));
            show("nested " + n, () -> Records.nested(n));
            show("shapes " + n, () -> Records.shapes(n));
        }
        show("wrong", () -> Records.wrong(2));
    }
}
