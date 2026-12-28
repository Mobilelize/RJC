package shapes;

public final class TablesMain {
    interface Run { Object run(); }
    static void show(String name, Run run) {
        try { System.out.println(name + " " + run.run()); } catch (Throwable thrown) { System.out.println(name + " " + thrown); }
    }
    public static void main(String[] args) {
        for (int x = -1; x < 12; x++) {
            int n = x;
            show("hash", () -> Tables.hash(n, n * 3));
            show("walk", () -> Tables.walk(n));
            show("numbers", () -> Tables.numbers(n));
            show("real", () -> Tables.real(n));
            show("dirs", () -> Tables.dirs(n));
            for (int y = -1; y < 3; y++) { int m = y; show("rows", () -> Tables.rows(n, m)); }
        }
        show("passed", Tables::passed);
    }
}
