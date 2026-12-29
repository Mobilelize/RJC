package shapes;

import java.util.function.Supplier;

public final class MakersMain {
    private MakersMain() {}

    private static void show(String name, Supplier<Object> call) {
        String text;
        try {
            text = String.valueOf(call.get());
        } catch (NullPointerException failure) {
            text = "null";
        } catch (RuntimeException failure) {
            text = failure.toString();
        }
        System.out.println(name + " " + text);
    }

    public static void main(String[] args) {
        for (int n = -8; n < 14; n++) {
            int m = n;
            show("names " + n, () -> Makers.names(m));
            show("doubled " + n, () -> Makers.doubled(m));
            show("outer " + n, () -> Makers.outer(m));
            show("required " + n, () -> Makers.required(m));
            show("nulls " + n, () -> Makers.nulls(m));
        }
    }
}
