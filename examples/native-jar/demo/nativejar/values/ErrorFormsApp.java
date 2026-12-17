package demo.nativejar.values;

public final class ErrorFormsApp {
    private ErrorFormsApp() {}

    public static void main(String[] args) {
        StringBuilder kinds = new StringBuilder();
        for (int code = -2; code < 16000; code++) kinds.append(ErrorForms.kindOf(code)).append(code % 500 == 0 ? '\n' : ' ');
        System.out.println(kinds);
        for (int number = -2; number < 5; number++) System.out.println(ErrorForms.halves(number));
        for (String text : new String[] {"12", "", "x", "99999999999", "-99999999999"}) System.out.println(ErrorForms.inside(text));
        System.out.println(ErrorForms.other(5) + " " + ErrorForms.memory(-1));
    }
}
