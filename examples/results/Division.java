import dev.rjc.runtime.IntResult;

public final class Division {
    enum DivisionError { DIVISION_BY_ZERO }

    static IntResult<DivisionError> divide(int numerator, int denominator) {
        if (denominator == 0) return IntResult.err(DivisionError.DIVISION_BY_ZERO);
        return IntResult.ok(numerator / denominator);
    }

    public static void main(String[] args) {
        for (int denominator : new int[]{2, 0}) {
            String message = switch (divide(84, denominator)) {
                case IntResult.Ok(int value) -> Integer.toString(value);
                case IntResult.Err(var error) -> switch (error) {
                    case DIVISION_BY_ZERO -> "division by zero";
                };
            };
            System.out.println(message);
        }
    }
}
