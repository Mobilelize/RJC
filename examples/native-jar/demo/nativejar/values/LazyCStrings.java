package demo.nativejar.values;

import dev.rjc.rust.alloc.ffi.CString;
import dev.rjc.rust.alloc.ffi.FromVecWithNulError;
import dev.rjc.rust.alloc.ffi.IntoStringError;
import dev.rjc.rust.alloc.ffi.NulError;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.cell.LazyCell;
import dev.rjc.rust.core.ffi.CStr;
import dev.rjc.rust.core.ffi.FromBytesUntilNulError;
import dev.rjc.rust.core.ffi.FromBytesWithNulError;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.sync.LazyLock;

/** LazyCell, LazyLock, CStr and CString in native code. */
public final class LazyCStrings {
    private LazyCStrings() {}

    /** Uses the value only for an even number: the function runs once at most. */
    public static int lazily(int n, int divisor) {
        LazyCell<Integer> cell = new LazyCell<>(() -> 100 / divisor);
        int sum = 0;
        for (int i = 0; i < n; i++) {
            if (i % 2 == 0) sum += LazyCell.force(cell);
        }
        Option<Integer> made = LazyCell.get(cell);
        return sum * 2 + (made.isSome() ? 1 : 0);
    }

    public static int locked(int x) {
        LazyLock<Integer> lock = new LazyLock<>(() -> x * 3);
        boolean waits = LazyLock.get(lock).isNone();
        var place = LazyLock.forceMut(lock);
        place.set(place.get() + 1);
        return waits ? LazyLock.force(lock) : -1;
    }

    /** A value that is not Copy is lent. */
    public static long lent(String text) {
        LazyCell<CString> made = new LazyCell<>(() -> CString.tryNew(text).unwrap());
        return made.deref().asBytes().len() * 10L + made.deref().asCStr().countBytes();
    }

    /** The length of a text up to its nul, or where the nul is, negative. */
    public static long check(String text) {
        Result<CString, NulError> made = CString.tryNew(text);
        if (made.isErr()) return -made.unwrapErr().nulPosition();
        CString string = made.unwrap();
        CStr lent = string.asCStr();
        return lent.toBytesWithNul().len() * 100L + lent.index(1).countBytes();
    }

    public static long read(SliceU8 bytes) {
        Result<CStr, FromBytesUntilNulError> until = CStr.fromBytesUntilNul(bytes);
        if (until.isErr()) return -1;
        long first = until.unwrap().countBytes();
        Result<CStr, FromBytesWithNulError> whole = CStr.fromBytesWithNul(bytes);
        if (whole.isOk()) return first * 10;
        return first * 10 + whole.unwrapErr().interiorNul().unwrap();
    }

    public static long text(SliceU8 bytes) {
        Result<CString, FromVecWithNulError> made = CString.fromVecWithNul(bytes.toVec());
        if (made.isErr()) return -made.unwrapErr().intoBytes().len();
        Result<RustString, IntoStringError> text = made.unwrap().intoString();
        if (text.isOk()) return text.unwrap().len();
        return 100 + text.unwrapErr().utf8Error().validUpTo();
    }

    public static boolean order(String left, String right) {
        CString a = CString.tryNew(left).unwrap();
        CString b = CString.tryNew(right).unwrap();
        CString c = a.clone();
        return a.cmp(b).isLt() && a.eq(c) && a.asCStr().cmp(b.asCStr()).isLt();
    }

    public static int error() {
        IoError error = IoError.fromNulError(CString.tryNew("\0").unwrapErr());
        return error.kind().variant();
    }
}
