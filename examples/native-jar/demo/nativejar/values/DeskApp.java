package demo.nativejar.values;

/** Runs {@link Desk}, also with what its constructor refuses. */
public final class DeskApp {
    private DeskApp() {}

    private static void show(String text) {
        StringBuilder ascii = new StringBuilder();
        for (char unit : text.toCharArray()) ascii.append(unit < 128 ? String.valueOf(unit) : "\\u" + Integer.toHexString(unit));
        System.out.println(ascii);
    }

    public static void main(String[] args) {
        for (String name : new String[] {"oak ", "", "\u00e9\ud83d\ude00", null}) {
            try (Desk desk = new Desk(name, new Desk.Pen("red", 2), 3, new Desk.Size(2, 1.25))) {
                show(desk.add("blue") + " " + desk.add("blue") + desk.last());
                show(desk.find("blue") + "" + desk.find("none") + desk.size(new int[] {1, 2}, new Desk.Size(7, 0)));
                try {
                    desk.add("bad");
                } catch (IllegalArgumentException expected) {
                    show(expected.getMessage());
                }
                show(desk.text().length() + desk.text());
            } catch (IllegalArgumentException | NullPointerException expected) {
                show(expected instanceof NullPointerException ? "null" : expected.getMessage());
            }
        }
    }
}
