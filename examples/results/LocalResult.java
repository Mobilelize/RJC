import dev.rjc.rust.core.result.Result;

public final class LocalResult {
    public static int calculate(int value) {
        if (Result.<Integer, String>ok(value) instanceof Result.Ok<Integer, String> ok) {
            return ok.value() * 3;
        }
        return -1;
    }
}
