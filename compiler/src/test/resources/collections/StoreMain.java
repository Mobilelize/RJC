package shapes;

public final class StoreMain {
    interface Run { Object run(); }

    static void show(String name, Run run) {
        try {
            System.out.println(name + " " + run.run());
        } catch (Throwable thrown) {
            String message = thrown instanceof NullPointerException ? "" : " " + thrown.getMessage();
            System.out.println(name + " " + thrown.getClass().getName() + message);
        }
    }

    public static void main(String[] args) {
        for (int n = 0; n < 12; n++) {
            try (Store store = new Store(n)) {
                show("text " + n, store::text);
                for (int i = 0; i < 5; i++) {
                    int x = i;
                    show("add " + n, () -> store.add(x * n(x), x));
                    show("count " + n, () -> store.count(x));
                    show("turn " + n, () -> store.turn(x));
                }
                show("text " + n, store::text);
                store.clear();
                show("text " + n, store::text);
                show("turn " + n, () -> store.turn(3));
            }
        }
    }

    static int n(int x) { return x % 2 + 1; }
}
