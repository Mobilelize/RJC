package demo.nativejar.shapes;

public final class PileApp {
    private PileApp() {}

    public static void main(String[] arguments) {
        try (Pile pile = new Pile(0.5)) {
            pile.addCircle(2); pile.addBox(2, 3, 4); pile.addBox(1, 1, 1);
            System.out.println(pile.sum() + " " + pile.most());
            for (int n = 0; n < 9; n++) System.out.println(pile.tried(n));
        }
    }
}
