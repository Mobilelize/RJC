package demo.nativejar.values;

public final class HelperResultsApp {
    private HelperResultsApp() {}

    public static void main(String[] args) {
        for (int number = -3; number < 13; number++) System.out.print(HelperResults.quarters(number) + " ");
        for (String text : new String[] {"12", "", "x", "99999999999"}) System.out.print(HelperResults.parsed(text) + " ");
        System.out.println();
        for (int count = 0; count < 5; count++) System.out.println(HelperResults.vectors(count) + " " + HelperResults.nested(count));
        for (int code = -1; code < 3; code++) System.out.println(HelperResults.texts(code, "hello") + " " + HelperResults.texts(code, ""));
    }
}
