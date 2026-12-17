package demo.nativejar.values;

import dev.rjc.rust.Panic;

public final class TimeFormsApp {
    private TimeFormsApp() {}

    public static void main(String[] args) {
        for (int value = 0; value < 4; value++) {
            System.out.println(TimeForms.measured(value * 100) + " " + TimeForms.shifted(value * 3L + 1, value * 250_000_000)
                    + " " + TimeForms.reaches(value * 1000L) + " " + TimeForms.reaches(-1L - value) + " " + TimeForms.dated(1_000_000_000L + value, value * 100)
                    + " " + TimeForms.dated(value, 999_999_999));
        }
        System.out.println(TimeForms.plausible() + " " + TimeForms.rested(0) + " " + TimeForms.rested(3));
        for (int value = 0; value < 2; value++) {
            try {
                System.out.println(TimeForms.failing(value));
            } catch (Panic panic) {
                System.out.println("panic");
            }
        }
    }
}
