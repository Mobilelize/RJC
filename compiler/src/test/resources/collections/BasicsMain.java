package shapes;

public final class BasicsMain {
    interface Run { Object run(); }
    static void show(String name, Run run) {
        try { System.out.println(name + " " + run.run()); } catch (Throwable thrown) { System.out.println(name + " " + thrown); }
    }
    public static void main(String[] args) {
        for (int x = -3; x < 8; x++) {
            int n = x;
            show("chain", () -> Basics.chain(n)); show("steps", () -> Basics.steps(n)); show("order", () -> Basics.order(n));
            show("arguments", () -> Basics.arguments(n)); show("loop", () -> Basics.loop(n)); show("fill", () -> Basics.fill(n));
            show("elements", () -> Basics.elements(n)); show("outside", () -> Basics.outside(n)); show("widths", () -> Basics.widths(n * 37));
            show("shortened", () -> Basics.shortened(n)); show("chosen", () -> Basics.chosen(n)); show("text", () -> Basics.text(n));
            show("choices", () -> Basics.choices(n)); show("lists", () -> Basics.lists(n)); show("divided", () -> Basics.divided(n));
        }
    }
}
